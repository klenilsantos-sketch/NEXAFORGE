#!/usr/bin/env python3
"""
Validador rigoroso de binários ELF64 ARM64 (arm64-v8a) e APKs do NexaForge Studio.

Verifica sem depender de ferramentas externas:
  - Cabeçalho ELF64 little-endian, ET_DYN (shared object), EM_AARCH64 (183)
  - Alinhamento PT_LOAD >= 16384 (16 KB page size exigido pelo Android 15/16)
  - Tabela dinâmica (DT_NEEDED, DT_SONAME, DT_RPATH, DT_RUNPATH)
  - Bloqueio de dependências de host/Termux (ex.: libz.so.1, libiconv.so, /data/data/com.termux)
  - Presença de símbolos JNI obrigatórios para libnexaforge_native.so e libstable_diffusion_core.so
  - Validação completa de APK (--apk): .so obrigatórias, assets do tokenizer e coerência de libc++_shared.so
"""

from __future__ import annotations

import argparse
import os
import struct
import sys
import zipfile
from typing import Dict, List, Optional, Set, Tuple

ELF_MAGIC = b"\x7fELF"
ELFCLASS64 = 2
ELFDATA2LSB = 1
ET_DYN = 3
EM_AARCH64 = 183

PT_LOAD = 1
PT_DYNAMIC = 2

SHT_STRTAB = 3
SHT_DYNSYM = 11

DT_NULL = 0
DT_NEEDED = 1
DT_STRTAB = 5
DT_SYMTAB = 6
DT_STRSZ = 10
DT_SONAME = 14
DT_RPATH = 15
DT_RUNPATH = 29

REQUIRED_JNI_SYMBOLS: Dict[str, List[str]] = {
    "libnexaforge_native.so": [
        "Java_com_nexaforge_studio_NexaForgeApp_nativeAbiInfo",
        "Java_com_nexaforge_studio_NexaForgeApp_nativeParseWeightedPrompt",
        "Java_com_nexaforge_studio_NexaForgeApp_nativeComputeChamferDistance",
    ],
    "libstable_diffusion_core.so": [
        "Java_com_nexaforge_studio_NexaForgeApp_nativeSdCoreAbiInfo",
        "Java_com_nexaforge_studio_service_ImageBackendService_nativeStartBackend",
        "Java_com_nexaforge_studio_service_ImageBackendService_nativeStopBackend",
        "Java_com_nexaforge_studio_service_ImageBackendService_nativeIsBackendRunning",
    ],
}

MIN_BYTES_BY_LIB: Dict[str, int] = {
    "libMNN.so": 500_000,
    "libnexaforge_native.so": 10_000,
    "libstable_diffusion_core.so": 500_000,
}

# Bibliotecas Bionic/NDK permitidas no DT_NEEDED de um .so empacotado em APK Android arm64-v8a
ALLOWED_CORE_DT_NEEDED: Set[str] = {
    "libc.so",
    "libm.so",
    "libdl.so",
    "liblog.so",
    "libandroid.so",
    "libz.so",
    "libjnigraphics.so",
    "libOpenSLES.so",
    "libEGL.so",
    "libGLESv2.so",
    "libGLESv3.so",
    "libvulkan.so",
    "libcamera2ndk.so",
    "libmediandk.so",
    "libc++_shared.so",
    "libMNN.so",
    "libOpenCL.so",
}

FORBIDDEN_PATH_FRAGMENTS = (
    "/data/data/com.termux",
    "/data/user/",
    "/usr/lib",
    "/usr/local",
)


class ElfError(Exception):
    pass


def _read_cstr(data: bytes, offset: int) -> str:
    if offset < 0 or offset >= len(data):
        return ""
    end = data.find(b"\x00", offset)
    if end == -1:
        end = len(data)
    return data[offset:end].decode("utf-8", errors="replace")


def parse_elf64(data: bytes) -> dict:
    if len(data) < 64:
        raise ElfError(f"Arquivo muito pequeno ({len(data)} bytes) para cabeçalho ELF64")
    if data[:4] != ELF_MAGIC:
        raise ElfError("Assinatura mágica ELF (\\x7fELF) ausente")
    if data[4] != ELFCLASS64:
        raise ElfError(f"Classe ELF inválida ({data[4]}), esperado ELFCLASS64 (2)")
    if data[5] != ELFDATA2LSB:
        raise ElfError(f"Endianness inválido ({data[5]}), esperado little-endian (1)")

    e_type, e_machine, e_version, _e_entry, e_phoff, e_shoff, _e_flags, e_ehsize, e_phentsize, e_phnum, e_shentsize, e_shnum, _e_shstrndx = struct.unpack_from(
        "<HHIQQQIHHHHHH", data, 16
    )

    if e_type != ET_DYN:
        raise ElfError(f"Tipo ELF inválido (e_type={e_type}), esperado ET_DYN ({ET_DYN})")
    if e_machine != EM_AARCH64:
        raise ElfError(f"Arquitetura ELF inválida (e_machine={e_machine}), esperado EM_AARCH64 ({EM_AARCH64})")

    load_segments: List[Tuple[int, int, int, int, int]] = []
    dynamic_seg: Optional[Tuple[int, int]] = None

    for i in range(e_phnum):
        off = e_phoff + i * e_phentsize
        if off + 56 > len(data):
            break
        p_type, p_flags, p_offset, p_vaddr, _p_paddr, p_filesz, p_memsz, p_align = struct.unpack_from(
            "<IIQQQQQQ", data, off
        )
        if p_type == PT_LOAD:
            load_segments.append((p_vaddr, p_filesz, p_memsz, p_offset, p_align))
        elif p_type == PT_DYNAMIC:
            dynamic_seg = (p_offset, p_filesz)

    def vaddr_to_offset(vaddr: int) -> Optional[int]:
        for seg_vaddr, seg_filesz, seg_memsz, seg_offset, _align in load_segments:
            if seg_vaddr <= vaddr < seg_vaddr + max(seg_filesz, seg_memsz):
                delta = vaddr - seg_vaddr
                if delta <= seg_filesz:
                    return seg_offset + delta
        return None

    needed_idx: List[int] = []
    soname_idx: Optional[int] = None
    rpath_idx: List[int] = []
    runpath_idx: List[int] = []
    dt_strtab_vaddr: Optional[int] = None
    dt_strsz: Optional[int] = None

    if dynamic_seg is not None:
        dyn_off, dyn_sz = dynamic_seg
        pos = dyn_off
        end = min(len(data), dyn_off + dyn_sz)
        while pos + 16 <= end:
            d_tag, d_val = struct.unpack_from("<qQ", data, pos)
            pos += 16
            if d_tag == DT_NULL:
                break
            elif d_tag == DT_NEEDED:
                needed_idx.append(d_val)
            elif d_tag == DT_SONAME:
                soname_idx = d_val
            elif d_tag == DT_RPATH:
                rpath_idx.append(d_val)
            elif d_tag == DT_RUNPATH:
                runpath_idx.append(d_val)
            elif d_tag == DT_STRTAB:
                dt_strtab_vaddr = d_val
            elif d_tag == DT_STRSZ:
                dt_strsz = d_val

    dynstr_bytes = b""
    if dt_strtab_vaddr is not None:
        str_off = vaddr_to_offset(dt_strtab_vaddr)
        if str_off is not None and str_off < len(data):
            if dt_strsz and str_off + dt_strsz <= len(data):
                dynstr_bytes = data[str_off : str_off + dt_strsz]
            else:
                dynstr_bytes = data[str_off:]

    needed = [_read_cstr(dynstr_bytes, i) for i in needed_idx if dynstr_bytes]
    soname = _read_cstr(dynstr_bytes, soname_idx) if (soname_idx is not None and dynstr_bytes) else None
    rpaths = [_read_cstr(dynstr_bytes, i) for i in rpath_idx if dynstr_bytes]
    runpaths = [_read_cstr(dynstr_bytes, i) for i in runpath_idx if dynstr_bytes]

    # Símbolos exportados (.dynsym)
    exported_syms: Set[str] = set()
    if e_shoff > 0 and e_shnum > 0 and e_shentsize >= 64:
        sections = []
        for i in range(e_shnum):
            soff = e_shoff + i * e_shentsize
            if soff + 64 > len(data):
                break
            sh_fields = struct.unpack_from("<IIQQQQIIQQ", data, soff)
            sections.append(sh_fields)
        for sh in sections:
            sh_type = sh[1]
            if sh_type == SHT_DYNSYM:
                sym_off, sym_size, sh_link, sym_entsize = sh[4], sh[5], sh[6], max(24, sh[9])
                sym_str = dynstr_bytes
                if 0 <= sh_link < len(sections) and sections[sh_link][1] == SHT_STRTAB:
                    st = sections[sh_link]
                    sym_str = data[st[4] : st[4] + st[5]]
                if sym_str:
                    count = sym_size // sym_entsize
                    for idx in range(count):
                        entry_off = sym_off + idx * sym_entsize
                        if entry_off + 24 > len(data):
                            break
                        st_name, st_info, _st_other, st_shndx, _st_value, _st_size = struct.unpack_from(
                            "<IBBHQQ", data, entry_off
                        )
                        # Exportado = definido (st_shndx != 0) e global/weak
                        bind = (st_info >> 4) & 0xF
                        if st_shndx != 0 and bind in (1, 2) and st_name > 0:
                            name = _read_cstr(sym_str, st_name)
                            if name:
                                exported_syms.add(name)

    return {
        "size": len(data),
        "load_aligns": [seg[4] for seg in load_segments],
        "needed": needed,
        "soname": soname,
        "rpaths": rpaths,
        "runpaths": runpaths,
        "exported_syms": exported_syms,
    }


def validate_so_bytes(
    lib_name: str,
    data: bytes,
    strict_16k: bool = True,
    strict_dt_needed: bool = True,
    check_jni: bool = True,
) -> Tuple[dict, List[str], List[str]]:
    errors: List[str] = []
    warnings: List[str] = []

    info = parse_elf64(data)
    min_size = MIN_BYTES_BY_LIB.get(lib_name, 1024)
    if info["size"] < min_size:
        errors.append(f"{lib_name}: tamanho {info['size']} bytes abaixo do mínimo esperado ({min_size} bytes)")

    aligns = info["load_aligns"]
    if not aligns:
        errors.append(f"{lib_name}: nenhum segmento PT_LOAD encontrado")
    elif any(a < 16384 for a in aligns):
        msg = f"{lib_name}: alinhamento PT_LOAD {[hex(a) for a in aligns]} menor que 0x4000 (16 KB Android 15/16)"
        if strict_16k:
            errors.append(msg)
        else:
            warnings.append(msg)

    for path_entry in info["rpaths"] + info["runpaths"]:
        if any(frag in path_entry for frag in FORBIDDEN_PATH_FRAGMENTS):
            errors.append(f"{lib_name}: RPATH/RUNPATH proibido aponta para ambiente host/Termux: '{path_entry}'")

    for dep in info["needed"]:
        if "/" in dep or any(frag in dep for frag in FORBIDDEN_PATH_FRAGMENTS):
            errors.append(f"{lib_name}: DT_NEEDED contém caminho absoluto/Termux proibido: '{dep}'")
        elif ".so." in dep:
            errors.append(f"{lib_name}: DT_NEEDED versionado incompatível com bionic Android: '{dep}'")
        elif strict_dt_needed and dep not in ALLOWED_CORE_DT_NEEDED:
            errors.append(f"{lib_name}: DT_NEEDED não permitido fora do NDK/Android Bionic: '{dep}'")

    if check_jni and lib_name in REQUIRED_JNI_SYMBOLS:
        missing_syms = [s for s in REQUIRED_JNI_SYMBOLS[lib_name] if s not in info["exported_syms"]]
        if missing_syms:
            errors.append(f"{lib_name}: símbolos JNI obrigatórios ausentes: {', '.join(missing_syms)}")

    return info, errors, warnings


def validate_so_file(
    path: str,
    strict_16k: bool = True,
    strict_dt_needed: bool = True,
    check_jni: bool = True,
) -> int:
    lib_name = os.path.basename(path)
    with open(path, "rb") as f:
        data = f.read()
    try:
        info, errors, warnings = validate_so_bytes(
            lib_name,
            data,
            strict_16k=strict_16k,
            strict_dt_needed=strict_dt_needed,
            check_jni=check_jni,
        )
    except ElfError as e:
        print(f"[ERRO] {path}: {e}", file=sys.stderr)
        return 1

    align_str = ", ".join(hex(a) for a in info["load_aligns"])
    needed_str = ", ".join(info["needed"]) if info["needed"] else "(nenhum)"
    print(f"[ELF64 ARM64] {lib_name}: {info['size']} bytes | PT_LOAD align=[{align_str}] | NEEDED=[{needed_str}]")
    if info["soname"]:
        print(f"              SONAME={info['soname']}")
    for w in warnings:
        print(f"  [AVISO] {w}")
    for err in errors:
        print(f"  [ERRO]  {err}", file=sys.stderr)
    return 1 if errors else 0


def validate_apk(apk_path: str) -> int:
    required_entries = [
        "lib/arm64-v8a/libMNN.so",
        "lib/arm64-v8a/libnexaforge_native.so",
        "lib/arm64-v8a/libstable_diffusion_core.so",
        "assets/mnn_sd15_tokenizer/tokenizer.json",
        "assets/mnn_sd15_tokenizer/tokenizer.mtok",
    ]
    strict_libs = {"libMNN.so", "libnexaforge_native.so", "libstable_diffusion_core.so"}
    errors: List[str] = []
    warnings: List[str] = []
    all_needed_cpp_shared = False
    packaged_arm64: Set[str] = set()

    with zipfile.ZipFile(apk_path, "r") as zf:
        names = set(zf.namelist())
        for req in required_entries:
            if req not in names:
                errors.append(f"Entrada obrigatória ausente no APK: {req}")

        so_entries = sorted(n for n in names if n.startswith("lib/arm64-v8a/") and n.endswith(".so"))
        for entry in so_entries:
            lib_name = os.path.basename(entry)
            packaged_arm64.add(lib_name)
            data = zf.read(entry)
            is_strict = lib_name in strict_libs
            try:
                info, lib_errs, lib_warns = validate_so_bytes(
                    lib_name,
                    data,
                    strict_16k=is_strict,
                    strict_dt_needed=is_strict,
                    check_jni=is_strict,
                )
                errors.extend(lib_errs)
                warnings.extend(lib_warns)
                if "libc++_shared.so" in info["needed"]:
                    all_needed_cpp_shared = True
                print(
                    f"[APK SO] {entry}: {info['size']} bytes | align={[hex(a) for a in info['load_aligns']]} | NEEDED={info['needed']}"
                )
            except ElfError as e:
                errors.append(f"{entry}: {e}")

        if all_needed_cpp_shared and "libc++_shared.so" not in packaged_arm64:
            errors.append(
                "Alguma biblioteca .so no APK exige libc++_shared.so em DT_NEEDED, mas lib/arm64-v8a/libc++_shared.so não está empacotada."
            )

    for w in warnings:
        print(f"[AVISO] {w}")
    for err in errors:
        print(f"[ERRO]  {err}", file=sys.stderr)
    return 1 if errors else 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Validador ELF64 ARM64 e APK para NexaForge Studio")
    parser.add_argument("targets", nargs="+", help="Caminhos para arquivos .so ou para um .apk (com --apk)")
    parser.add_argument("--apk", action="store_true", help="Valida o arquivo informado como APK")
    parser.add_argument("--allow-4k-align", action="store_true", help="Apenas avisa se PT_LOAD < 16 KB (ex.: STL externa)")
    parser.add_argument("--no-jni-check", action="store_true", help="Não exige tabela JNI")
    args = parser.parse_args()

    rc = 0
    for target in args.targets:
        if not os.path.isfile(target):
            print(f"[ERRO] Arquivo não encontrado: {target}", file=sys.stderr)
            rc = 1
            continue
        if args.apk:
            rc |= validate_apk(target)
        else:
            rc |= validate_so_file(
                target,
                strict_16k=not args.allow_4k_align,
                strict_dt_needed=True,
                check_jni=not args.no_jni_check,
            )
    return rc


if __name__ == "__main__":
    sys.exit(main())
