package com.musicgnom.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.Test;

public class SpectrumAudioProcessorTest {
    @Test
    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    public void bothOuterBarsRespond() throws Exception {
        assertEquals(28, SpectrumAudioProcessor.BANDS);
        SpectrumAudioProcessor.observing = true;
        try {
            for (int hz : new int[]{35, 16000}) {
                SpectrumAudioProcessor processor = new SpectrumAudioProcessor();
                processor.configure(new AudioProcessor.AudioFormat(48000, 1, C.ENCODING_PCM_FLOAT));
                processor.flush();
                ByteBuffer input = ByteBuffer.allocateDirect(512 * 4).order(ByteOrder.nativeOrder());
                for (int i = 0; i < 512; i++) {
                    input.putFloat((float) (0.8 * Math.sin(2.0 * Math.PI * hz * i / 48000)));
                }
                input.flip();
                processor.queueInput(input);
                assertTrue(SpectrumAudioProcessor.levels[hz == 35 ? 0 : 27] > 0.2f);
            }
        } finally {
            SpectrumAudioProcessor.clear();
            SpectrumAudioProcessor.observing = false;
        }
    }

    @Test
    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    public void trackSwitchDropsPartialWindowAndKeepsAudioUnchanged() throws Exception {
        SpectrumAudioProcessor processor = new SpectrumAudioProcessor();
        SpectrumAudioProcessor.observing = true;
        try {
            processor.configure(new AudioProcessor.AudioFormat(44100, 1, C.ENCODING_PCM_16BIT));
            processor.flush();
            ByteBuffer input = ByteBuffer.allocateDirect(2 * 768).order(ByteOrder.nativeOrder());
            for (int i = 0; i < 768; i++) input.putShort((short) (12000 * Math.sin(i * 0.1)));
            input.flip();
            ByteBuffer original = input.duplicate();
            processor.queueInput(input);
            assertEquals(original, processor.getOutput());

            processor.configure(new AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT));
            processor.flush();
            ByteBuffer silence = ByteBuffer.allocateDirect(512 * 8).order(ByteOrder.nativeOrder());
            processor.queueInput(silence);
            assertEquals(512 * 8, processor.getOutput().remaining());
            for (float v : SpectrumAudioProcessor.levels) assertEquals(0f, v, 0f);
        } finally {
            SpectrumAudioProcessor.clear();
            SpectrumAudioProcessor.observing = false;
        }
    }

    @Test
    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    public void initializesAndComputesPcm16SpectrumPassThrough() throws Exception {
        SpectrumAudioProcessor.clear();
        assertNotNull(SpectrumAudioProcessor.levels);
        assertEquals(SpectrumAudioProcessor.BANDS, SpectrumAudioProcessor.levels.length);

        SpectrumAudioProcessor processor = new SpectrumAudioProcessor();
        AudioProcessor.AudioFormat fmt = new AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT);
        assertEquals(fmt, processor.configure(fmt));
        processor.flush();
        assertTrue(processor.isActive());

        // Feed 1024 stereo frames of a 400 Hz sine wave (matches band index 9)
        SpectrumAudioProcessor.observing = true;
        int frames = 1024;
        ByteBuffer input = ByteBuffer.allocateDirect(frames * 2 * 2).order(ByteOrder.nativeOrder());
        for (int i = 0; i < frames; i++) {
            short sample = (short) (Math.sin(2.0 * Math.PI * 400.0 * i / 44100.0) * 24000.0);
            input.putShort(sample);
            input.putShort(sample);
        }
        input.flip();
        processor.queueInput(input);
        assertEquals(0, input.remaining());

        ByteBuffer out = processor.getOutput();
        assertEquals(frames * 4, out.remaining());

        float[] lvls = SpectrumAudioProcessor.levels;
        assertTrue("400 Hz band should react to 400 Hz sine", lvls[9] > 0.25f);

        SpectrumAudioProcessor.clear();
        for (float v : SpectrumAudioProcessor.levels) {
            assertEquals(0f, v, 0.0001f);
        }
        SpectrumAudioProcessor.observing = false;
    }

    @Test
    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    public void supportsFloatPcmPassThrough() throws Exception {
        SpectrumAudioProcessor processor = new SpectrumAudioProcessor();
        AudioProcessor.AudioFormat fmt = new AudioProcessor.AudioFormat(48000, 1, C.ENCODING_PCM_FLOAT);
        assertEquals(fmt, processor.configure(fmt));
        processor.flush();
        assertTrue(processor.isActive());

        SpectrumAudioProcessor.observing = true;
        int frames = 600;
        ByteBuffer input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder());
        for (int i = 0; i < frames; i++) {
            input.putFloat((float) (Math.sin(2.0 * Math.PI * 1050.0 * i / 48000.0) * 0.8));
        }
        input.flip();
        processor.queueInput(input);
        assertEquals(0, input.remaining());
        assertEquals(frames * 4, processor.getOutput().remaining());
        assertTrue("1050 Hz band should react to float PCM sine", SpectrumAudioProcessor.levels[13] > 0.2f);
        SpectrumAudioProcessor.clear();
        SpectrumAudioProcessor.observing = false;
    }
}
