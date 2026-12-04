# Regras de Contribuição e Execução — NexaForge Studio

## 1. Disciplina de Etapas
- O desenvolvimento segue estritamente a ordem das Etapas 0 a 15 definidas no Manual 1 e Manual 2.
- É proibido pular etapas ou implementar código de etapas futuras sem autorização explícita.
- Toda etapa só é encerrada após verificação/teste do escopo e entrega do relatório (concluído, pendente, falhou, arquivos alterados e evidências).

## 2. Regras de Honestidade Técnica e Integridade
- Não simular recursos, pesos de modelos, benchmarks ou resultados de execução.
- Se faltar modelo, runtime, biblioteca, SDK ou permissão, exibir estado ausente/bloqueado e parar para explicar o bloqueio.
- Não apagar trabalho válido: manter backups antes de qualquer alteração estrutural.
- Não misturar UI React (`STUDIO/src`) ou Python/Kivy (`STUDIO/app`) dentro do APK Android principal.

## 3. Regras de Licenciamento e Rastreabilidade
- Nunca remover cabeçalhos de copyright, avisos ou arquivos `LICENSE` de trechos reutilizados.
- Todo código adaptado de `local-dream`, `MagicWX` ou `STUDIO` deve registrar origem e licença compatível antes de ser copiado.
- Nenhum componente sob licença não comercial (`CC BY-NC 4.0`, `PolyForm Noncommercial 1.0.0`) pode ser tratado como comercializável sem autorização/revisão jurídica prévia.

## 4. Central de Personalização (Salvo vs. Validado vs. Compilado vs. Aplicado)
- **Salvo:** rascunho gravado no workspace com diff e backup da versão anterior.
- **Validado:** sintaxe/estrutura/testes verificados para a linguagem do arquivo.
- **Compilado:** binário/APK ou `.so` gerado via Gradle/CMake/NDK (obrigatório para Kotlin/Java/C++/JNI/layouts Compose).
- **Aplicado:** versão instalada e aprovada em health check, marcável como estável (com rollback preservado).

## 5. Checklist Obrigatório por Arquivo Novo ou Modificado (Manual 2, Seção 20)
Para todo arquivo novo ou alterado a partir da Etapa 1, registrar:
- [ ] Caminho exato no repositório
- [ ] Nome da classe/função
- [ ] Responsabilidade única
- [ ] Quem chama este arquivo
- [ ] Quais arquivos este arquivo chama
- [ ] Contrato de entrada e saída
- [ ] Dependências Gradle/Python/CMake
- [ ] Tratamento de erro e cancelamento
- [ ] Teste unitário
- [ ] Teste de integração
- [ ] Status: salvo / validado / compilado / aplicado
- [ ] Licença e origem, se código reutilizado
