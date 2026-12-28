/** Small text is hard to recognize, so screenshots are enlarged first. */
async function enlarge(file: Blob): Promise<HTMLCanvasElement> {
  const image = await createImageBitmap(file);
  const scale = image.width * image.height > 6_000_000 ? 1 : 2;
  const canvas = document.createElement("canvas");
  canvas.width = image.width * scale;
  canvas.height = image.height * scale;
  const context = canvas.getContext("2d")!;
  context.imageSmoothingQuality = "high";
  context.drawImage(image, 0, 0, canvas.width, canvas.height);
  image.close();
  return canvas;
}

/** Reads the text in an image. This runs inside the browser, so the image is never uploaded. */
export async function readText(file: Blob): Promise<string> {
  const canvas = await enlarge(file);
  // Loaded on first use, because most visits never need it.
  const { createWorker, OEM, PSM } = await import("tesseract.js");
  const worker = await createWorker("eng", OEM.LSTM_ONLY, {
    workerPath: "/ocr/worker.min.js",
    corePath: "/ocr",
    langPath: "/ocr",
    workerBlobURL: false, // our Content Security Policy does not allow blob: workers
  });
  try {
    // "Single block" keeps each table row on one line, so a day stays next to its room.
    await worker.setParameters({ tessedit_pageseg_mode: PSM.SINGLE_BLOCK });
    return (await worker.recognize(canvas)).data.text;
  } finally {
    await worker.terminate();
  }
}
