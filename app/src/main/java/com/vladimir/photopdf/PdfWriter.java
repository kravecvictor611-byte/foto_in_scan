package com.vladimir.photopdf;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;

final class PdfWriter {
    private PdfWriter() {}

    // pageSize: A4 = 0, US Letter = 1, photo proportion = 2.
    static void write(ContentResolver resolver, List<PhotoPage> pages, int pageSize,
                      int margin, File output) throws IOException {
        PdfDocument document = new PdfDocument();
        try {
            for (int i = 0; i < pages.size(); i++) {
                PhotoPage item = pages.get(i);
                // Decode from the original URI, never from the small editor/preview bitmap.
                // Crop and rotate on the PDF canvas so there is no second full-size bitmap.
                Bitmap bitmap = ImageTools.decodeForPdf(resolver, item.uri, item.filter != 0);
                try {
                    int x = Math.min(bitmap.getWidth() - 1, Math.max(0,
                            Math.round(item.left * bitmap.getWidth())));
                    int y = Math.min(bitmap.getHeight() - 1, Math.max(0,
                            Math.round(item.top * bitmap.getHeight())));
                    int r = Math.min(bitmap.getWidth(), Math.max(x + 1,
                            Math.round(item.right * bitmap.getWidth())));
                    int b = Math.min(bitmap.getHeight(), Math.max(y + 1,
                            Math.round(item.bottom * bitmap.getHeight())));
                    Rect crop = new Rect(x, y, r, b);
                    if (item.filter != 0) {
                        // PDF canvases do not support Paint color filters reliably.
                        // Apply the filter at the decoded image's pixel resolution first.
                        Bitmap filtered = Bitmap.createBitmap(crop.width(), crop.height(),
                                Bitmap.Config.ARGB_8888);
                        try {
                            Canvas filterCanvas = new Canvas(filtered);
                            filterCanvas.drawColor(Color.WHITE);
                            filterCanvas.drawBitmap(bitmap, crop,
                                    new RectF(0, 0, crop.width(), crop.height()),
                                    ImageTools.paint(item.filter));
                        } catch (RuntimeException e) {
                            filtered.recycle();
                            throw e;
                        }
                        bitmap.recycle();
                        bitmap = filtered;
                        crop.set(0, 0, bitmap.getWidth(), bitmap.getHeight());
                    }
                    int rotation = ((item.rotation % 360) + 360) % 360;
                    boolean sideways = rotation == 90 || rotation == 270;
                    int photoW = sideways ? crop.height() : crop.width();
                    int photoH = sideways ? crop.width() : crop.height();
                    boolean landscape = photoW > photoH;
                    int width, height;
                    if (pageSize == 2) {
                        width = 595;
                        height = Math.max(1, Math.round(width * photoH / (float) photoW));
                    } else {
                        width = pageSize == 0 ? 595 : 612;
                        height = pageSize == 0 ? 842 : 792;
                        if (landscape) { int temp = width; width = height; height = temp; }
                    }
                    int inset = Math.min(margin, Math.min(width, height) / 4);
                    PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(width, height, i + 1).create();
                    PdfDocument.Page pdfPage = document.startPage(info);
                    Canvas canvas = pdfPage.getCanvas();
                    canvas.drawColor(Color.WHITE);
                    float availableW = width - inset * 2f;
                    float availableH = height - inset * 2f;
                    float scale = Math.min(availableW / photoW, availableH / photoH);
                    float w = photoW * scale, h = photoH * scale;
                    float left = (width - w) / 2f, top = (height - h) / 2f;
                    canvas.save();
                    canvas.translate(left + w / 2f, top + h / 2f);
                    canvas.rotate(rotation);
                    float sourceW = crop.width() * scale, sourceH = crop.height() * scale;
                    canvas.drawBitmap(bitmap, crop,
                            new RectF(-sourceW / 2f, -sourceH / 2f, sourceW / 2f, sourceH / 2f),
                            ImageTools.paint(0));
                    canvas.restore();
                    document.finishPage(pdfPage);
                } finally {
                    bitmap.recycle();
                }
            }
            try (FileOutputStream stream = new FileOutputStream(output)) {
                document.writeTo(stream);
            }
        } finally {
            document.close();
        }
    }
}
