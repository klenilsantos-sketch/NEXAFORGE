# Manifestos de Modelos — NexaForge Studio

Nenhum peso de modelo (Stable Diffusion 1.5, MediaPipe Tasks, TFLite ou ONNX) é embutido por padrão no repositório nesta etapa.

Cada modelo compatível adicionado em etapas futuras deverá possuir manifesto JSON próprio contendo:
- `modelId`
- `task` (`segmentation`, `refinement`, `image_generation`)
- `runtime` (`tflite`, `mediapipe_tasks`, `onnx`, `mnn`)
- `abi` (`arm64-v8a`)
- `license` e `sourceUrl`
- `sha256`
- `minPhysicalRamMb` e limites suportados
