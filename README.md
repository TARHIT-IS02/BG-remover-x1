# CutOut Lab

Minimal offline Android background remover that runs and compares 4 subject-segmentation engines on the same photo: **ML Kit**, **MODNet**, **EdgeSAM**, and **U2NetP**.

## Where to Put Your Model Files

Copy your `.onnx` files (and any accompanying `.onnx.data` files) into these separate folders before pushing to GitHub:

- `app/src/main/assets/models/modnet/` — place your MODNet `.onnx` file (any filename ending in `.onnx` is auto-detected)
- `app/src/main/assets/models/edgesam/` — place both EdgeSAM `.onnx` files:
  - encoder filename must contain `encoder` (e.g., `edge_sam_3x_encoder.onnx`)
  - decoder filename must contain `decoder` (e.g., `edge_sam_3x_decoder.onnx`)
- `app/src/main/assets/models/u2netp/` — place your U2NetP `.onnx` file (any filename ending in `.onnx` is auto-detected)

**ML Kit** needs no model file (downloaded automatically via Google Play Services).

## Git LFS (if any model is > 50 MB)

GitHub rejects regular files over 100 MB. `.gitattributes` is already configured to track `*.onnx`, `*.onnx.data`, and `*.tflite`:

```bash
git lfs install
git lfs track "*.onnx" "*.onnx.data" "*.tflite"
git add .gitattributes
```

## Build APK with GitHub Actions

1. Create a new GitHub repository.
2. Push this project (with your models copied into the folders above) to the `main` branch.
3. Open the **Actions** tab on GitHub.
4. Select **Build APK** and wait for it to finish (or click **Run workflow**).
5. Download the **`CutOutLab-debug`** artifact (contains the debug APK).

## Tech Stack

- Kotlin 2.0.21, Jetpack Compose, Material 3, MVVM (`ViewModel` + `StateFlow`)
- Gradle 8.9, AGP 8.7.3, JDK 17, `minSdk 26`, `targetSdk 35`, `compileSdk 35`
- ONNX Runtime Android `1.23.0` (`com.microsoft.onnxruntime:onnxruntime-android`)
- ML Kit Subject Segmentation `16.0.0-beta1` (`com.google.android.gms:play-services-mlkit-subject-segmentation`)

## Notes

- See `MODEL_REPORT.md` for expected tensor contracts, preprocessing details, and verification notes.
- Missing models are gracefully disabled in the UI (`model missing`) and never crash the app.
