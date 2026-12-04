import { ImportedEditorImage } from './PhonePreviewTypes';

const SUPPORTED_EXT_RE = /\.(jpe?g|png|webp|heic|heif|bmp|gif|avif)$/i;

export type CropPresetWeb = '1:1' | '4:5' | '16:9' | 'Central 80%';

function loadHtmlImage(src: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = () =>
      reject(
        new Error(
          'Não foi possível decodificar o arquivo selecionado. Verifique se é uma imagem JPEG, PNG, WEBP ou HEIF válida.'
        )
      );
    img.src = src;
  });
}

function readFileAsDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        resolve(reader.result);
      } else {
        reject(new Error('Falha ao ler os dados da imagem selecionada.'));
      }
    };
    reader.onerror = () => reject(new Error('Erro ao abrir o arquivo selecionado.'));
    reader.readAsDataURL(file);
  });
}

export async function importImageFileToCanvas(
  file: File,
  maxEdgePx = 1600
): Promise<ImportedEditorImage> {
  const mime = (file.type || '').toLowerCase().trim();
  const isKnownImageMime = mime.startsWith('image/') && mime !== 'image/svg+xml';
  const hasKnownExtension = SUPPORTED_EXT_RE.test(file.name || '');

  if (!isKnownImageMime && !hasKnownExtension && mime !== '' && mime !== 'application/octet-stream') {
    throw new Error(`Formato não suportado (${mime}). Selecione JPEG, PNG, WEBP ou HEIF.`);
  }

  let objectUrl: string | null = null;
  try {
    let img: HTMLImageElement;
    if (typeof URL !== 'undefined' && typeof URL.createObjectURL === 'function') {
      objectUrl = URL.createObjectURL(file);
      img = await loadHtmlImage(objectUrl).catch(async () => {
        const dataSrc = await readFileAsDataUrl(file);
        return loadHtmlImage(dataSrc);
      });
    } else {
      const dataSrc = await readFileAsDataUrl(file);
      img = await loadHtmlImage(dataSrc);
    }

    const originalWidth = img.naturalWidth || img.width;
    const originalHeight = img.naturalHeight || img.height;
    if (originalWidth <= 0 || originalHeight <= 0) {
      throw new Error('Dimensões inválidas na imagem selecionada.');
    }

    let sampleSize = 1;
    const maxRawEdge = Math.max(originalWidth, originalHeight);
    while (maxRawEdge / sampleSize > maxEdgePx) {
      sampleSize *= 2;
    }

    const workingWidth = Math.max(1, Math.round(originalWidth / sampleSize));
    const workingHeight = Math.max(1, Math.round(originalHeight / sampleSize));

    const canvas = document.createElement('canvas');
    canvas.width = workingWidth;
    canvas.height = workingHeight;
    const ctx = canvas.getContext('2d');
    if (!ctx) {
      throw new Error('Contexto gráfico 2D indisponível neste navegador.');
    }
    ctx.drawImage(img, 0, 0, workingWidth, workingHeight);

    const outputMime = mime === 'image/jpeg' || mime === 'image/jpg' ? 'image/jpeg' : 'image/png';
    const dataUrl = canvas.toDataURL(outputMime, 0.92);

    return {
      dataUrl,
      fileName: file.name || 'imagem_importada.png',
      mimeType: mime || outputMime,
      originalWidth,
      originalHeight,
      workingWidth,
      workingHeight,
      sampleSize,
      fileSizeKb: Math.max(1, Math.round(file.size / 1024)),
    };
  } finally {
    if (objectUrl) {
      URL.revokeObjectURL(objectUrl);
    }
  }
}

export async function rotateDataUrl90(
  dataUrl: string
): Promise<{ dataUrl: string; width: number; height: number }> {
  const img = await loadHtmlImage(dataUrl);
  const canvas = document.createElement('canvas');
  canvas.width = img.height;
  canvas.height = img.width;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Contexto 2D indisponível.');
  ctx.translate(canvas.width / 2, canvas.height / 2);
  ctx.rotate(Math.PI / 2);
  ctx.drawImage(img, -img.width / 2, -img.height / 2);
  return {
    dataUrl: canvas.toDataURL('image/png'),
    width: canvas.width,
    height: canvas.height,
  };
}

export async function cropDataUrlPreset(
  dataUrl: string,
  preset: CropPresetWeb
): Promise<{ dataUrl: string; width: number; height: number }> {
  const img = await loadHtmlImage(dataUrl);
  const w = img.width;
  const h = img.height;

  let cropW = w;
  let cropH = h;
  if (preset === 'Central 80%') {
    cropW = Math.max(1, Math.round(w * 0.8));
    cropH = Math.max(1, Math.round(h * 0.8));
  } else {
    const [rw, rh] = preset === '1:1' ? [1, 1] : preset === '4:5' ? [4, 5] : [16, 9];
    const targetAspect = rw / rh;
    const currentAspect = w / h;
    if (currentAspect > targetAspect) {
      cropW = Math.max(1, Math.round(h * targetAspect));
      cropH = h;
    } else {
      cropW = w;
      cropH = Math.max(1, Math.round(w / targetAspect));
    }
  }

  const left = Math.max(0, Math.floor((w - cropW) / 2));
  const top = Math.max(0, Math.floor((h - cropH) / 2));

  const canvas = document.createElement('canvas');
  canvas.width = cropW;
  canvas.height = cropH;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Contexto 2D indisponível.');
  ctx.drawImage(img, left, top, cropW, cropH, 0, 0, cropW, cropH);

  return {
    dataUrl: canvas.toDataURL('image/png'),
    width: cropW,
    height: cropH,
  };
}

export async function computeSha256Hex(payload: string): Promise<string> {
  if (typeof crypto !== 'undefined' && crypto.subtle) {
    const encoded = new TextEncoder().encode(payload);
    const digest = await crypto.subtle.digest('SHA-256', encoded);
    return Array.from(new Uint8Array(digest))
      .map((b) => b.toString(16).padStart(2, '0'))
      .join('');
  }
  let hash = 2166136261;
  for (let i = 0; i < payload.length; i++) {
    hash ^= payload.charCodeAt(i);
    hash = Math.imul(hash, 16777619);
  }
  return (hash >>> 0).toString(16).padStart(64, '0');
}
