# Image tools

The Image tools screen (`:feature-image`) has one tab per tool. All of them run on the phone and work on one
image or a batch; batches above `BatchPolicy.INLINE_LIMIT` run in WorkManager so they finish if the app is closed.

| Tab | What it does |
| --- | --- |
| Resize | Exam and common presets are listed before a photo is picked. With one photo and a preset, a frame in the preset's shape is shown on the photo: drag it or pull its corners to choose what ends up in the resized picture. |
| Crop | Fixed shapes (1:1, 4:3, 3:4, 16:9) or **Custom**, a free-form frame with corner and edge handles (`CropMath`, `FreeCropBox`). |
| Rotate, Compress | Rotate turns in 90° steps and flips, so it has no framing step. |
| Convert | JPG, PNG, WebP and HEIC output (HEIC needs a hardware encoder). HEIC, WebP, PNG and JPG input. **PDF** puts every picked image into one PDF, a page per image at the image's own size. |
| Edit | A look (original, high-contrast black and white, document), brightness, contrast and saturation, a line of text in a chosen font and colour, and the exam name and date bar. Live before/after preview. |
| Enhance | Two switches that work on their own or together: **Pixel clarity** (on-device AI restore with a bundled Real-ESRGAN model, then auto contrast and vibrance; the classic Natural Enhance is the fallback) and **Beautify** (skin smoothing, balanced exposure and a light warm grade). A 0–100% strength slider and optional 2x or 4x Lanczos upscaling. Live before/after preview. |
| Remove background | Cuts out the person (MediaPipe multiclass selfie model run with LiteRT, bundled) and puts white, exam blue, a see-through background, any colour or a picked photo behind them. Live before/after preview. |
| Text (OCR) | Opens the OCR screen ([OCR.md](OCR.md)). |

## Edit

* **Document** is the Scan tool's clean-paper filter (`ScanFiltering`, shared with Scan): an illumination map
  flattens shadows and yellow paper to white while ink stays dark.
* **Black and white**, **brightness**, **contrast** and **saturation** are one 4x5 colour matrix
  (`ImageEffectMath.colorMatrix`), applied with `ColorMatrixColorFilter`. Each slider runs from -100 to 100.
  Black and white is a real monochrome print: the photo's 1st and 99th luminance percentiles
  (`ImageEffectMath.grayLevels`) are stretched to black and white with 15% extra punch, so even a dull photo turns
  clearly black and white.
* **Text on the photo**: one line at the top, middle or bottom, 2–20% of the photo height (6% by default, the
  **Text size** slider) and shrunk to fit the width. Six bundled fonts that cover both English and Hindi
  (Devanagari): Modern (Poppins), Classic (Martel), Typewriter (Glegoo), Tall (Khand), Handwriting (Kalam) and Fun
  (Yatra One), about 1.7 MB in all, SIL Open Font License (`core-processing/src/main/assets/fonts/OFL.txt`). The
  phone's own font families were dropped because many phones map several of them to one font, and none of them
  changes Hindi text. A sample line shows the typed text in the chosen font and colour as you pick them. Eight
  colour swatches plus a custom hue and shade picker; every colour gets a soft outline in the opposite tone, so it
  reads on any photo.
* A live before/after preview right under the photo updates a moment after each change.
* **Name and date bar**: the strip many exam forms ask for. A white (or black) band across the bottom fifth of the
  photo with up to two centred lines, name and date (today's date is filled in). With "Keep the file between 20 and
  50 KB" on, the output is a JPEG searched into 20 KiB to 50 kB, so it is inside the window whichever way a portal
  counts a kilobyte; if even the lowest quality is too big the photo is scaled down, and if the smallest file is
  too small it is padded.

## Enhance

### AI restore (Pixel clarity)

Pixel clarity runs **Real-ESRGAN general x4v3** (BSD-3-Clause, about 2.4 MB with float16 weights,
`core-processing/src/main/assets/models/realesr_general_x4v3_fp16.tflite`, built by
`tools/ai-model/build_realesr_tflite.py`) on the phone with LiteRT, on the CPU with 4 threads. Nothing is downloaded and
no pixel leaves the phone (`AiRestorer`, maths in `core-domain/.../image/enhance/AiRestoreMath.kt`).

1. **Find the photo's real resolution.** A soft photo saved at 1600 px often holds no more detail than a sharp 400 px
   one. On a copy of at most 768 px, the smallest long side (256 to 512 px) that the photo can be shrunk to and
   enlarged back from while losing at most 2 levels of luminance (RMS) is the size the model gets. A sharp photo
   gets 512 px. Fed at that size the model rebuilds the blur into clean edges; fed at full size it would keep it.
2. **Restore.** The model enlarges that copy 4x, in 128 x 128 tiles with 10 px of shared context so seams do not show.
3. **Detail transfer.** The original's own fine detail that the small copy did not carry (original minus the small
   copy enlarged) is added back at 80%, with noise coring that follows the measured noise level, so a sharp, large
   photo keeps every real detail and grain does not return.
4. **Strength** mixes the result with the original (default 80%). Auto contrast and vibrance (`ToneVibrance`) follow,
   then Beautify's steps when that switch is on.

2x and 4x come out of the same model result. The live preview keeps the last model result (up to 2048 x 2048), so
moving the Strength slider does not run the model again. The model takes a few seconds on a mid-range phone. If it
cannot run (for example when memory is short), Enhance falls back to the classic pipeline below.

### Classic Natural Enhance (fallback)

Natural Enhance (`core-domain/.../image/enhance/NaturalEnhancer.kt`) restores clarity without changing colour or
skin tone. It works only on luminance (Y of BT.601 YCbCr) and adds the final change equally to R, G and B, so Cb and
Cr, the colour of each pixel, stay exactly as they were. Dark and brown skin is never lightened or tinted.

1. **Edge-preserving denoise.** A self-guided filter on Y removes sensor noise and JPEG speckle. Its strength
   follows the noise measured in the picture, and part of the original is mixed back so skin keeps its texture.
2. **Clarity.** A two-scale unsharp mask with noise coring restores fine detail and local contrast. It is softer on
   skin, so faces do not look plastic.
3. **Gentle spot healing.** Inside skin-coloured areas, small dark spots are lifted part of the way toward their
   surroundings. Eyes, brows, lips, hair and text are left alone.
4. **Detail recovery.** A stronger unsharp mask at the scale a soft photo lost (1 to 4 px, growing with the photo)
   with noise-aware coring, and overshoot control: a pixel may not leave the range of its 3 x 3 neighbourhood by
   more than 6 levels, which keeps strong sharpening free of halos and bright rims. Skin gets 15% of it.
5. **Large-scale clarity** (`LocalContrast.kt`). The luminance is split into an edge-preserving base (a guided
   filter computed on a 256 px copy, with its coefficients read back at full size, a "fast guided filter") and the
   detail above it, and the detail is amplified (up to 2.4x at full strength). Flat and hazy photos look crisp and
   three-dimensional. Skin, deep shadows and bright highlights get less of it.
6. **Auto contrast, exposure and vibrance** (`ToneVibrance.kt`). The 0.5th to 99.5th luminance percentiles are
   stretched toward the full range (at most 1.4x), pivoting on the photo's own mean, so flat photos gain depth
   without getting brighter. Only a clearly dark or washed-out photo has its brightness nudged (at most 18
   levels). Dull colours get up to 30% more saturation, rich ones less. Skin takes only half of the contrast change
   and a quarter of the vibrance, so faces keep their natural tone, and the hue of every pixel is kept.

The **Strength** slider (0–100%) scales every step, and 0% returns the photo unchanged. **Output size** can be the
original size, or 2x or 4x with Lanczos-3 resampling (`LanczosResampler`, in bands so memory stays low). The long
side is capped at 3072 px. While the tool is open, a live before/after preview is computed on a 1024 px copy a
moment after each change. Drag the split line to compare, or tap to open full screen with pinch-to-zoom.

### Beautify

Beautify (`core-domain/.../image/enhance/Beautifier.kt`) is the portrait half of Enhance and has its own switch.

1. **Skin smoothing.** Each channel is blurred (two box passes, radius about 1/220 of the short side, 2 to 10 px)
   and mixed back only on skin-coloured pixels and only where the pixel is close to its blur, so eyes, lashes,
   lips, hair and outlines stay sharp. A fifth of the fine texture is always kept.
2. **Balanced exposure.** A gamma curve moves the median brightness toward a pleasant mid level (gamma clamped to
   0.7–1.4), deep shadows are lifted a little and a soft S-curve adds depth.
3. **Colour grade.** A light warm tone, at most 7 levels more red and less blue in mid tones and highlights.

It runs band by band with a 20-row halo, so a large photo uses little memory and gives exactly the same result as
the whole picture at once (`BeautifierTest`). With both switches on, smoothing runs first, then Pixel clarity,
then the grade.

This is classic signal processing, not an AI model. The app has no network access to download one.

Tests: `LocalContrastTest` checks that a hazy picture gains local contrast without changing its brightness, that
banded and whole-picture results match, that only luminance moves and that skin gets much less. `NaturalEnhancerTest`
also checks that a blurred edge gets clearly steeper without dark or bright rims, that zero strength is an identity, that colour means do not move at any
strength, that dark skin is not lightened, that noise drops while texture stays, and that small spots are softened
but text is not. `ToneVibranceTest` checks that a dull photo gains contrast and colour, hue is kept, mean
brightness stays, a dark photo is lifted only a little, and skin keeps its tone. `LanczosResamplerTest` covers the
upscaling. On the emulator, `ImageProcessorTest` runs Enhance through the real engine (a warm photo keeps its tone,
a flat photo gains contrast) and checks that black and white is truly grey and higher in contrast.

## Remove background

`BackgroundRemoval` (`core-processing`) scales an upright copy to at most 640 px on its long side and
`PersonSegmenter` runs MediaPipe's `selfie_multiclass_256x256` model (Apache 2.0, see
`core-processing/src/main/assets/models/NOTICE.txt`) with LiteRT. The photo is padded to a square so people are not
squashed; person = 1 - P(background), so hair, body, face, clothes and accessories all count. The model file is in
the app's assets, so nothing is downloaded and the photo never leaves the phone. Unlike the old selfie model it
finds whole bodies at any distance and is far more confident on raised arms and busy rooms. The mask is still
coarse, so `PersonMatte` (`core-domain`) cleans it up in plain code:

0. **Subject clean-up** (`MaskRefinement`). Hysteresis connected components keep only regions that contain a
   confident seed at least 8% the size of the largest, so specks, shadows and furniture islands go while weakly
   detected limbs attached to the body stay; gaps (arm and body) are never filled. In the uncertain band a 16^3
   colour histogram learned from the sure person and sure background (both eroded) adds colour evidence, which
   opens background-coloured gaps and firms person-coloured edges.

1. **Edge refinement.** A colour guided filter (He et al.) with the photo as the guide snaps the outline to the
   photo's real edges of hair, ears and shoulders and gives see-through strands partial opacity. Its coefficients
   are computed on the 640 px copy and read back at full size, so the edge follows full-resolution detail.
2. **Colour clean-up.** Edge pixels mix the person with the old background, which leaves a coloured fringe on a new
   background. Blur-fusion foreground estimation (Forte and Pitié 2020) estimates the local person and background
   colours and removes the old background's share.

A smoothstep curve (`BackgroundMath`), whose width follows the **Edge softness** slider, then sets how firm the
edge is, and the person is blended over:

* **White** or **Exam blue** (the light blue many exam and passport forms ask for), or any **Colour**.
* **Transparent**: saved as PNG (or WebP if chosen), since JPEG has no transparency.
* **Your photo**: decoded and cover-scaled to exactly the photo's size.

It is made for people (portraits, selfies, exam photos). When no person is found, the preview and the run say so
(`AppError.NoPersonFound`) instead of returning an empty background. Tests: `PersonMatteTest` (the refined
outline has less than half the error of the coarse mask, full-size reads keep the edge sharp, an edge pixel loses
the old background's colour, banded cutting matches per-pixel reads), `BackgroundMathTest` (edge curve,
mask scaling, blending, see-through, the no-person check and JSON round trips) and `BackgroundOptionsTest`.

## Previews

Every image tool shows the picked photo right away, with its size, format and exact byte count. After a run, a
before/after card shows both versions. The expand icon on any preview opens it full screen: pinch to zoom, drag to move, double-tap to reset. PDF previews page through every page there. A finished run belongs to
the tab that made it: switching tabs shows that tool's own options, and the results come back on their own tab
(`ImageToolUiState.shownJob`, tested in `ImageToolUiStateTest`). PDF results are shown as
rendered pages (`PdfRenderer`). Every output is checked to be non-empty before it is offered for saving
(`requireContent`).

## Order and batches

Effects run after the geometry (rotate, crop, resize), in this order: background replacement, Natural Enhance,
document filter, colour matrix, name and date bar, text. They are part of `ImageRequest` and `ImageBatchSpec` as `ImageEffects`, which is
serializable so background batches carry them; batch files written before this change still read back with no
effects.

Pictures with effects are worked on at no more than 24 megapixels (`ImagePlan.MAX_EFFECT_PIXELS`, for example
6000 x 4000). Effects keep several full-size copies of the picture, so a 50 MP photo at full size would need about
400 MB and could be killed on phones with 2 to 3 GB of RAM. Smaller photos, and runs that already resize, are not
affected.
