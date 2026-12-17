package com.musicgnom.app;

import android.graphics.Bitmap;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

/** Called only by artwork workers. Reuse the bundled recognizer during a batch. */
final class CoverText {
    private static TextRecognizer reader;

    static synchronized boolean containsSite(Bitmap image) {
        int side = Math.max(image.getWidth(), image.getHeight());
        if (side < 32) return false;
        Bitmap sample = side >= 384 && side <= 640 ? image : Bitmap.createScaledBitmap(image,
            Math.max(1, image.getWidth() * 512 / side), Math.max(1, image.getHeight() * 512 / side), true);
        try {
            if (reader == null) reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            String text = Tasks.await(reader.process(InputImage.fromBitmap(sample, 0))).getText();
            return CoverPlaceholder.hasSite(text);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception unavailable) {
            android.util.Log.w("CoverText", "Artwork text recognition unavailable", unavailable);
        } finally {
            if (sample != image) sample.recycle();
        }
        return false;
    }
}
