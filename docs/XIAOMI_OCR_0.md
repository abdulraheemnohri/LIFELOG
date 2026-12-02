# Xiaomi-OCR-0 integration

## What is included in LIFELOG now

LIFELOG Android includes an offline image-to-text workflow powered by the bundled Google ML Kit Text Recognition v2 dependency:

1. Open the Journal and choose **Scan image with OCR**.
2. Select an image using Android's system photo picker.
3. Recognition runs on-device; LIFELOG does not upload the selected image.
4. Review and correct the extracted text.
5. Choose **Add to diary** to prefill a new diary entry, then save it through the encrypted vault repository.

The picker grants access only to the selected item. LIFELOG does not request broad photo-library access or camera permission for this workflow. OCR output is not saved automatically; the user must review and save it.

## Xiaomi-OCR-0 model

The requested Xiaomi-OCR-0 is a 0.8B vision-language model based on Qwen3.5-0.8B. It supports document parsing, OCR-oriented visual question answering, key-information extraction, tables and formulas. The upstream project documents an experimental Ollama BF16 package of approximately 1.8 GB.

Upstream project: https://github.com/xiaomi-research/Xiaomi-OCR-0  
Model card: https://huggingface.co/SeerRay-Lab/Xiaomi-OCR-0  
Ollama package: https://ollama.com/longwayxu/xiaomi-ocr-0:bf16

### Windows 10 local model setup (optional)

Install Ollama for Windows, then run the repository helper from PowerShell:

```powershell
.\scripts\setup-xiaomi-ocr.ps1
```

To pull the model and immediately open an interactive session:

```powershell
.\scripts\setup-xiaomi-ocr.ps1 -RunModel
```

Keep inference on the same computer where possible. Model files and runtime memory requirements are substantially larger than the bundled on-device OCR engine. Actual speed depends on RAM, CPU, GPU and available acceleration. The upstream BF16 conversion is experimental; do not assume it reproduces the original checkpoint's benchmark scores.

### Platform and privacy boundary

- The Android LIFELOG integration in this revision uses bundled ML Kit and is fully on-device.
- Xiaomi-OCR-0 is documented as a desktop/local-model option, not silently downloaded or run inside the Android APK.
- The upstream supported examples use Ollama, SGLang or vLLM. They do not provide a verified Android LiteRT/NNAPI deployment package for this app.
- LIFELOG does not yet send selected images to an Ollama endpoint, either over localhost or LAN. This is intentionally not enabled: sending an image to another machine changes the privacy boundary and requires explicit endpoint configuration, a clear consent prompt, authentication/TLS decisions and transfer limits.
- No Xiaomi model weights are bundled in the APK. The optional model must be downloaded separately by the user.

## Follow-up work before claiming full Xiaomi integration

1. Implement a user-configured, authenticated local inference connector for the desktop app.
2. Add explicit per-image consent and a visible destination indicator before any network transfer.
3. Bound image size, request duration and response length; reject redirects to untrusted hosts.
4. Add PDF page batching, structured Markdown/table preservation and KIE workflows.
5. Evaluate the chosen quantization against a fixed LIFELOG OCR test corpus before recommending it for production use.
6. Only add Android native inference after a supported mobile runtime conversion, device-memory profiling and Pixel-class hardware tests.

## License and attribution

The Xiaomi-OCR-0 upstream repository/model card identifies the project as Apache-2.0 licensed. Review the exact model artifact and its license metadata before redistributing any weights. LIFELOG does not redistribute the model weights.
