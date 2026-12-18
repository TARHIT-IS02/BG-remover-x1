# MODEL_REPORT.md

> **Notice:** `BG remove models.zip` exceeded the 45 MiB upload sync limit and was not readable inside the generation sandbox. Therefore, **no ONNX/TFLite files were inspected directly or bundled in this archive**. All three local ONNX engines use **official upstream defaults** with **runtime tensor inspection and folder-based auto-discovery**.

## Model Status & Drop-In Folders

| Engine | Folder | Status | Format | Runtime Detection |
| --- | --- | --- | --- | --- |
| ML Kit | (Gradle dependency) | Ready | Play Services unbundled | `com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1` |
| MODNet | `app/src/main/assets/models/modnet/` | Missing (manual drop-in) | ONNX (`.onnx`) | First `*.onnx` in folder |
| EdgeSAM | `app/src/main/assets/models/edgesam/` | Missing (manual drop-in) | ONNX encoder + decoder | Files matching `*encoder*.onnx` & `*decoder*.onnx` |
| U2NetP | `app/src/main/assets/models/u2netp/` | Missing (manual drop-in) | ONNX (`.onnx`) | First `*.onnx` in folder |

If a folder does not contain the required `.onnx` file(s), the app does **not** crash: the corresponding chip is disabled and labeled **`model missing`**.

## Expected I/O Contracts (Official Upstream Defaults)

### 1. ML Kit Subject Segmentation
- **Artifact:** `com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1`
- **Model Delivery:** Dynamic via Google Play Services (`ModuleInstallClient` + manifest `com.google.mlkit.vision.DEPENDENCIES=subject_segment`)
- **Input:** `InputImage.fromBitmap(src, 0)`
- **Output:** `foregroundConfidenceMask` (`FloatBuffer`, `[0..1]`, `width * height`)

### 2. MODNet
- **Input:** Runtime first input name, default `[1, 3, 512, 512]` (NCHW, `float32`, RGB)
- **Preprocessing:** Resize to model spatial size (reads static H×W if fixed, else `512×512`), scale to `[0, 1]`, normalize `mean=[0.5, 0.5, 0.5]`, `std=[0.5, 0.5, 0.5]`
- **Output:** Runtime first output name, `[1, 1, H, W]` alpha matte (`float32`)
- **Postprocessing:** Unit-probability clamp (or sigmoid if outside `[-0.05, 1.05]`), bilinear upscale to source size

### 3. EdgeSAM (Encoder + Decoder)
- **Encoder Input:** Runtime first input name, default `[1, 3, 1024, 1024]` (NCHW, `float32`, RGB)
- **Encoder Preprocessing:** Top-left letterbox resize keeping aspect ratio, zero-padded to square `1024×1024`, ImageNet `mean=[0.485, 0.456, 0.406]`, `std=[0.229, 0.224, 0.225]`
- **Encoder Output:** `image_embeddings` (`[1, C, H, W]`, `float32`)
- **Decoder Inputs (auto-matched by name):** `image_embeddings`, `point_coords` (`[1, 1, 2]`), `point_labels` (`[1, 1]`), plus optional `mask_input` (`[1, 1, 256, 256]`), `has_mask_input` (`[1]`), `orig_im_size` (`[2]`)
- **Auto-Selection:** Runs encoder once, then runs decoder on center point `(0.5, 0.5)` plus a 3×3 positive grid (10 prompts). Picks highest `iouScore * centrality * areaFactor` (prefers 5%–95% area).
- **Postprocessing:** Crops letterbox padding, applies sigmoid if logits, bilinear upscale to source size.

### 4. U2NetP
- **Input:** Runtime first input name (commonly `input.1`), default `[1, 3, 320, 320]` (NCHW, `float32`, RGB)
- **Preprocessing:** Resize to model spatial size (`320×320`), scale to `[0, 1]`, ImageNet `mean=[0.485, 0.456, 0.406]`, `std=[0.229, 0.224, 0.225]`
- **Output:** Prefers `d0` (else first output), `[1, 1, 320, 320]` saliency map
- **Postprocessing:** Min-max normalize to `[0, 1]`, bilinear upscale to source size.

## Risks & Items to Verify After Adding Models
1. **Normalization mismatch:** Some custom EdgeSAM/MODNet exports bake normalization inside the graph (expecting `[0..255]` or `[0..1]`). Verify mask quality on a sample image after building.
2. **External data files:** If any model uses `.onnx.data`, copy it into the same subfolder alongside the `.onnx` file. `OnnxSessionFactory` copies `.onnx`, `.onnx.data`, and `.data` files together to cache.
3. **EdgeSAM decoder signature:** Some exports expect `int64` or `float32` for `point_coords`/`point_labels`, or omit `mask_input`/`orig_im_size`. Adjust tensor dtype in `EdgeSamEngine.kt` if a specific export rejects `float32`.
4. **APK size & GitHub 100 MB limit:** Use Git LFS for any model > 50 MB (already configured in `.gitattributes`).
