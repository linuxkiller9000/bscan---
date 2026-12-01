# BScan model assets

All model files are downloaded by GitHub Actions and verified
with SHA-256 before being committed.

| File | Source | License | SHA-256 |
|---|---|---|---|
| tessdata_fast/ara.traineddata | https://github.com/tesseract-ocr/tessdata_fast | Apache-2.0 | e3206d3dc87fd50c24a0fb9f01838615911d25168f4e64415244b67d2bb3e729 |
| tessdata_fast/eng.traineddata | https://github.com/tesseract-ocr/tessdata_fast | Apache-2.0 | 7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2 |
| uvdoc/uvdoc.onnx | https://huggingface.co/PaddlePaddle/UVDoc_onnx | Apache-2.0 | 54cab30dc2cf347b4f3d6971c833b1c3d84f5ef17280f1f6d15796bff20e63d6 |
| ppocr/ppocr_det_v5_mobile.onnx | https://huggingface.co/PaddlePaddle/PP-OCRv5_mobile_det_onnx (inference.onnx) | Apache-2.0 | a431985659dc921974177a95adcfbb90fd9e51989a5e04d70d0b75f597b6e61d |
| ppocr/ppocr_rec_arabic_v5_mobile.onnx | https://huggingface.co/PaddlePaddle/arabic_PP-OCRv5_mobile_rec_onnx (inference.onnx) | Apache-2.0 | 799113ebf267fbe742deb99eb36e8d42c9ddc5291ceacf92add41b4d52a59110 |
| ppocr/ppocr_arabic_dict.txt | character_dict from the inference.yml of the same arabic_PP-OCRv5_mobile_rec_onnx repo (747 entries, one per line) | Apache-2.0 | 8f239c13f6c8b1bdf15f332a65a05002ddd4d99b9286a4bfaf6f0327c36ebbec |
