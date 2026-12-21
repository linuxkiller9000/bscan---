# OCR lab: running BScan's own models outside Android

The recogniser is the one part of BScan that cannot be exercised in a JVM test, because the engine only exists inside
the APK. It turns out it can be exercised on a desktop: the models under `assets/ppocr/` are ordinary ONNX files, and
numpy + onnxruntime + OpenCV are enough to run them.

    # once
    python3 -m pip install onnxruntime opencv-python-headless numpy
    unzip -o BScan-vX.apk 'assets/ppocr/*' -d /tmp/ppocr
    # then, per page
    python3 tools/ocr-lab/run.py page.jpg --models /tmp/ppocr/assets/ppocr --lang latin --json

That prints one line of text per recognised line with the confidence the recogniser gave it, which is exactly what
`OcrLineFilter` consumes.

## What this is and is not

The models are byte for byte the ones the phone runs. The **pipeline around them is not BScan's**: this script
reimplements PaddleOCR's detection (threshold 0.3, box threshold 0.5, unclip 1.5), perspective crops, the turn for
vertical lines, height-48 recognition and CTC decoding. So its output is real engine output on a real page, and it is
close to what the phone produces - but it is not a byte-exact replay, and it misses some lines the phone's own
preprocessing catches. Use it to measure what a rule does to real readings; do not quote it as "the app read this".

## The trap that costs an hour

**The exported graphs already end in a softmax.** Their output is a probability per class. Softmaxing it again - the
obvious thing to do when the tensor is called `logits` - flattens every confidence to about 1/838, so a perfectly
correct reading comes out at 0.002 and looks like a broken model. Check the range before transforming: if every value
is within [0, 1] and each row sums to 1, it is already a probability.

The same applies to confidence in general: a mean of per-character probabilities is what the filter sees, and it is not
comparable across scripts or models, so measure within one model rather than across two.

## What was measured with it

`docs/STATUS.md` has the run against nine of the owner's pages: 443 recognised lines, 303 kept, 140 dropped by the
filter's default rule, 5 kept but flagged as garbage. That is where `OcrLineFilter.SHORT_CONFIDENCE` (0.60) comes from
for the "Keep short readings" setting: at 0.60 the switch adds back 8 of 130 dropped short readings, and those are the
plausible ones; at 0.55 it starts adding noise.

No page images and no recognised text are committed to this repository. The numbers are aggregates.
