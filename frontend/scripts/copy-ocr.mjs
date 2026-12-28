// Serves the OCR engine and its English model from our own site instead of a CDN.
import { copyFileSync, mkdirSync } from "node:fs";

const files = [
  "tesseract.js/dist/worker.min.js",
  // The engine picks one of these, depending on what the browser's CPU supports.
  "tesseract.js-core/tesseract-core-lstm.wasm.js",
  "tesseract.js-core/tesseract-core-simd-lstm.wasm.js",
  "tesseract.js-core/tesseract-core-relaxedsimd-lstm.wasm.js",
  "@tesseract.js-data/eng/4.0.0_best_int/eng.traineddata.gz",
];

mkdirSync("public/ocr", { recursive: true });
for (const file of files) copyFileSync(`node_modules/${file}`, `public/ocr/${file.split("/").at(-1)}`);
