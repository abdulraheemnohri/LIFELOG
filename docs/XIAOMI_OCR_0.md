# Xiaomi-OCR-0 integration

## Android OCR

LIFELOG Android includes bundled Google ML Kit Text Recognition v2. Select Latin, Devanagari, Chinese, Japanese or Korean, choose an image from the Android system picker or capture a photo using the system camera, review the extracted text, then explicitly add it to a new encrypted diary entry. The selected script is remembered locally. Processing stays on the phone; no image is uploaded. Urdu and other Arabic-script OCR are not supported by these ML Kit recognizers. Google estimates bundled recognition models add about 4 MB per script architecture, so the four additional script engines increase the Android package by roughly 16 MB before ABI/package optimizations.

## Windows desktop Xiaomi-OCR-0

The Windows desktop Journal now exposes **Scan image or PDF with OCR** and uses the local Ollama HTTP API with the model `longwayxu/xiaomi-ocr-0:bf16`.

1. Install Ollama for Windows and start it.
2. In PowerShell, from the LIFELOG repository, run:

   ```powershell
   .\scripts\setup-xiaomi-ocr.ps1
   ```

   Add `-RunModel` to pull the model and start an interactive Ollama session.
3. Confirm Ollama is listening on `http://127.0.0.1:11434`.
4. In LIFELOG Windows, choose **Scan image or PDF with OCR**, select a PNG/JPG/JPEG/WEBP image or a bounded PDF, and explicitly approve the local-processing confirmation.
5. Review the extracted text. **Add to diary** opens the normal editor; text is persisted only when the user saves.

The connector defaults to `longwayxu/xiaomi-ocr-0:bf16`, accepts images up to 10 MiB and PDFs up to 25 MiB. PDFs are rasterized one page at a time at 120 DPI; each page is bounded to 2,000 PDF points per dimension and is sent to the local model sequentially. Combined extracted text is capped at 8 MiB, each model response at 2 MiB, and each request has a five-minute timeout. PDFBox is used only in the Windows/JVM target. The endpoint is hard-restricted to HTTP on the literal IPv4 loopback address 127.0.0.1, redirects are disabled, and remote/LAN hosts, credentials, custom paths and HTTPS URLs are rejected. No configurable remote endpoint is provided.

## Model details and limits

The requested Xiaomi-OCR-0 is a 0.8B vision-language model based on Qwen3.5-0.8B. It targets document parsing, OCR-oriented visual understanding, key-information extraction, tables and formulas. The upstream project documents an experimental Ollama BF16 package of approximately 1.8 GB.

- Upstream project: https://github.com/xiaomi-research/Xiaomi-OCR-0
- Model card: https://huggingface.co/SeerRay-Lab/Xiaomi-OCR-0
- Ollama package: https://ollama.com/longwayxu/xiaomi-ocr-0:bf16

The model is not bundled with LIFELOG. The BF16 Ollama conversion is experimental; performance and output quality depend on the Windows computer and have not been benchmarked by LIFELOG. The app does not automatically install Ollama or download model weights.

## Privacy boundary

- Android uses on-device ML Kit and does not send the selected image to another device.
- Windows sends the selected image to the user's own Ollama process at loopback address 127.0.0.1 only, after an explicit confirmation dialog.
- LIFELOG does not send the image to a LAN host or cloud endpoint. The connector rejects non-loopback endpoints and HTTP redirects.
- OCR output is not saved automatically. The user must review it and save through the normal vault-backed diary editor.
- As with any local process, other software running under the same Windows account may be able to inspect local process memory or communicate with the local Ollama service. This is not an OS-level sandbox.

## Remaining OCR work

1. Urdu and additional non-Latin OCR on Android and Windows.
2. PDF page batching, page ordering and a reviewable Markdown/table export.
3. Camera capture on Android and multi-image batch processing.
4. Benchmark Xiaomi-OCR-0 against a fixed LIFELOG document corpus, including Urdu, English, mixed-language and table samples.
5. Only add Android native Xiaomi model inference after a supported mobile runtime conversion, memory profiling and Pixel-class device tests.

## License and attribution

The Xiaomi-OCR-0 upstream repository/model card identifies the project as Apache-2.0 licensed. Review the exact model artifact's license metadata before redistributing weights. LIFELOG does not redistribute model weights.
