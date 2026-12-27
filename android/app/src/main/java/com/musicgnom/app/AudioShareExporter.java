package com.musicgnom.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.ByteArrayOutputStream;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.UUID;

/** Exports a separate attachment. Its media tags are independent of the share caption. */
final class AudioShareExporter {
    private static final float MIN_RATE = 0.5f;
    private static final float MAX_RATE = 1.5f;
    private static final long KEEP_SHARED_FILES_MS = 48L * 60L * 60L * 1000L;
    private static final String SHARE_DIR_NAME = "shared_audio";

    private AudioShareExporter() {}

    static File export(Context context, String path, String contentUri, double requestedRate,
                       String trackId, String displayTitle) throws Exception {
        float rate = (float) Math.max(MIN_RATE, Math.min(MAX_RATE,
            Double.isFinite(requestedRate) ? requestedRate : 1.0));
        File root = new File(context.getCacheDir(), SHARE_DIR_NAME);
        if (!root.exists() && !root.mkdirs()) throw new IOException("Cannot create audio share cache");
        removeExpiredShares(root);

        File shareDir = new File(root, "share_" + UUID.randomUUID().toString().replace("-", ""));
        if (!shareDir.mkdirs()) throw new IOException("Cannot create audio share folder");
        String[] tags = LocalArtwork.readTrackTags(context, path, contentUri);
        String title = displayTitle.trim().isEmpty() ? tags[1] : displayTitle.trim();
        File target = new File(shareDir, M4aTags.filename(title));
        File partial = new File(shareDir, "audio.partial");
        File pcm = new File(shareDir, "decoded.pcm");
        try {
            boolean remuxed = false;
            if (Math.abs(rate - 1.0f) < 0.0001f) {
                try {
                    remuxToM4a(context, path, contentUri, partial);
                    remuxed = true;
                } catch (Exception unsupportedRemux) {
                    // Some source codecs require AAC transcoding even at normal speed.
                    if (partial.exists() && !partial.delete()) throw new IOException("Cannot remove partial audio export", unsupportedRemux);
                }
            }
            if (!remuxed) encodeAtRate(context, path, contentUri, pcm, partial, rate);
            M4aTags.write(partial, title, tags[0], tags[2], cover(context, trackId, title, path, contentUri));
            publish(partial, target);
            return target;
        } catch (Exception failure) {
            if (partial.exists()) partial.delete();
            throw failure;
        } finally {
            if (pcm.exists()) pcm.delete();
        }
    }

    private static byte[] cover(Context context, String id, String title, String path, String uri) {
        Bitmap image = null;
        try {
            File chosen = CoverArtPlugin.existingCoverFile(context.getFilesDir(), id, title, true);
            if (chosen != null) image = BitmapFactory.decodeFile(chosen.getAbsolutePath());
            if (image == null) image = CoverArtPlugin.loadLocalArtworkBitmap(context, path, uri, 800);
            if (image == null) return null;
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
            return image.compress(Bitmap.CompressFormat.JPEG, 90, jpeg) ? jpeg.toByteArray() : null;
        } catch (RuntimeException unavailable) {
            return null;
        } finally {
            if (image != null) image.recycle();
        }
    }

    private static void publish(File partial, File target) throws IOException {
        if (!partial.isFile() || partial.length() <= 0L) throw new IOException("Audio export is empty");
        if (target.exists() && !target.delete()) throw new IOException("Cannot replace audio export");
        if (!partial.renameTo(target)) throw new IOException("Cannot finalize audio export");
        target.setLastModified(System.currentTimeMillis());
    }

    private static void removeExpiredShares(File root) {
        File[] children = root.listFiles();
        if (children == null) return;
        long cutoff = System.currentTimeMillis() - KEEP_SHARED_FILES_MS;
        for (File child : children) {
            if (!child.isDirectory() || !child.getName().startsWith("share_") || child.lastModified() >= cutoff) continue;
            deleteTree(child);
        }
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        file.delete();
    }

    private static MediaExtractor openExtractor(Context context, String path, String contentUri) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            if (contentUri != null && !contentUri.isEmpty()) {
                extractor.setDataSource(context, Uri.parse(contentUri), null);
            } else if (path != null && !path.isEmpty()) {
                extractor.setDataSource(path);
            } else {
                throw new IOException("Track source is missing");
            }
            return extractor;
        } catch (Exception failure) {
            extractor.release();
            if (failure instanceof IOException) throw (IOException) failure;
            throw new IOException("Cannot read audio source", failure);
        }
    }

    private static int firstAudioTrack(MediaExtractor extractor) throws IOException {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            MediaFormat format = extractor.getTrackFormat(i);
            String mime = format.getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("audio/")) return i;
        }
        throw new IOException("No audio track in source");
    }

    private static void remuxToM4a(Context context, String path, String contentUri, File output) throws Exception {
        MediaExtractor extractor = openExtractor(context, path, contentUri);
        MediaMuxer muxer = null;
        boolean muxerStarted = false;
        try {
            int audioTrack = firstAudioTrack(extractor);
            MediaFormat format = extractor.getTrackFormat(audioTrack);
            if (!MediaFormat.MIMETYPE_AUDIO_AAC.equals(format.getString(MediaFormat.KEY_MIME))) {
                throw new IOException("Transcode to AAC for M4A compatibility");
            }
            extractor.selectTrack(audioTrack);
            muxer = new MediaMuxer(output.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int muxerTrack = muxer.addTrack(format);
            muxer.start();
            muxerStarted = true;

            int maxSampleSize = 1024 * 1024;
            if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                maxSampleSize = Math.max(maxSampleSize, Math.min(16 * 1024 * 1024,
                    format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)));
            }
            ByteBuffer sample = ByteBuffer.allocateDirect(maxSampleSize);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean wroteSample = false;
            while (true) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled");
                sample.clear();
                int size = extractor.readSampleData(sample, 0);
                if (size < 0) break;
                if (size > sample.capacity()) throw new IOException("Audio sample exceeds remux buffer");
                info.set(0, size, Math.max(0L, extractor.getSampleTime()),
                    (extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                        ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                sample.position(0);
                sample.limit(size);
                muxer.writeSampleData(muxerTrack, sample, info);
                wroteSample = true;
                if (!extractor.advance()) break;
            }
            if (!wroteSample) throw new IOException("Empty audio track");
            muxerStarted = false;
            muxer.stop();
        } finally {
            if (muxer != null) {
                try { if (muxerStarted) muxer.stop(); } catch (RuntimeException ignored) {}
                muxer.release();
            }
            extractor.release();
        }
    }

    private static void encodeAtRate(Context context, String path, String contentUri, File pcmFile,
                                     File output, float rate) throws Exception {
        PcmInfo pcmInfo = decodeToPcm(context, path, contentUri, pcmFile);
        try (DataInputStream pcm = new DataInputStream(new BufferedInputStream(new FileInputStream(pcmFile), 65536))) {
            long frameSize = (long) pcmInfo.channels * 2L;
            long inputFrames = pcmFile.length() / frameSize;
            if (inputFrames <= 0L) throw new IOException("Decoded audio is empty");
            int sampleRate = Math.min(48000, pcmInfo.sampleRate);
            PcmResampler resampler = new PcmResampler(pcm, inputFrames, pcmInfo.channels,
                (double) rate * pcmInfo.sampleRate / sampleRate);
            encodePcm(resampler, sampleRate, pcmInfo.channels == 1 ? 1 : 2, output);
        }
    }

    private static PcmInfo decodeToPcm(Context context, String path, String contentUri, File pcmFile) throws Exception {
        MediaExtractor extractor = openExtractor(context, path, contentUri);
        MediaCodec decoder = null;
        boolean decoderStarted = false;
        MediaFormat decodedFormat = null;
        try (BufferedOutputStream raw = new BufferedOutputStream(new FileOutputStream(pcmFile, false), 64 * 1024)) {
            int audioTrack = firstAudioTrack(extractor);
            MediaFormat sourceFormat = extractor.getTrackFormat(audioTrack);
            String mime = sourceFormat.getString(MediaFormat.KEY_MIME);
            extractor.selectTrack(audioTrack);
            decoder = MediaCodec.createDecoderByType(mime);
            decoder.configure(sourceFormat, null, null, 0);
            decoder.start();
            decoderStarted = true;

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;
            while (!outputDone) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled");
                if (!inputDone) {
                    int inputIndex = decoder.dequeueInputBuffer(10_000L);
                    if (inputIndex >= 0) {
                        ByteBuffer input = decoder.getInputBuffer(inputIndex);
                        if (input == null) throw new IOException("Decoder input buffer unavailable");
                        input.clear();
                        int size = extractor.readSampleData(input, 0);
                        if (size < 0) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            long timeUs = Math.max(0L, extractor.getSampleTime());
                            decoder.queueInputBuffer(inputIndex, 0, size, timeUs, 0);
                            extractor.advance();
                        }
                    }
                }

                int outputIndex = decoder.dequeueOutputBuffer(info, inputDone ? 10_000L : 0L);
                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    decodedFormat = decoder.getOutputFormat();
                } else if (outputIndex >= 0) {
                    ByteBuffer outputBuffer = decoder.getOutputBuffer(outputIndex);
                    if (outputBuffer != null && info.size > 0) {
                        if (decodedFormat == null) decodedFormat = decoder.getOutputFormat();
                        appendPcm(raw, outputBuffer, info, decodedFormat);
                    }
                    outputDone = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    decoder.releaseOutputBuffer(outputIndex, false);
                }
            }
        } finally {
            if (decoder != null) {
                try { if (decoderStarted) decoder.stop(); } catch (RuntimeException ignored) {}
                decoder.release();
            }
            extractor.release();
        }
        if (decodedFormat == null) throw new IOException("Decoder did not report an audio format");
        int sampleRate = decodedFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        int channels = decodedFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        if (sampleRate <= 0 || channels <= 0) throw new IOException("Invalid decoded audio format");
        return new PcmInfo(sampleRate, channels);
    }

    private static void appendPcm(BufferedOutputStream raw, ByteBuffer buffer, MediaCodec.BufferInfo info,
                                  MediaFormat format) throws IOException {
        int encoding = format.containsKey(MediaFormat.KEY_PCM_ENCODING)
            ? format.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
        int start = info.offset;
        int end = info.offset + info.size;
        if (start < 0 || end < start || end > buffer.capacity()) throw new IOException("Invalid decoded PCM buffer");
        buffer.position(start);
        buffer.limit(end);
        if (encoding == AudioFormat.ENCODING_PCM_16BIT) {
            byte[] chunk = new byte[buffer.remaining()];
            buffer.get(chunk);
            raw.write(chunk);
            return;
        }
        if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
            ByteBuffer floats = buffer.slice().order(ByteOrder.LITTLE_ENDIAN);
            byte[] chunk = new byte[(floats.remaining() / 4) * 2];
            ByteBuffer shorts = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN);
            while (floats.remaining() >= 4) {
                float value = Math.max(-1.0f, Math.min(1.0f, floats.getFloat()));
                shorts.putShort((short) Math.round(value * 32767.0f));
            }
            raw.write(chunk);
            return;
        }
        throw new IOException("Unsupported decoded PCM encoding: " + encoding);
    }

    private static void encodePcm(PcmResampler resampler, int sampleRate, int channels, File output) throws Exception {
        MediaFormat format = MediaFormat.createAudioFormat("audio/mp4a-latm", sampleRate, channels);
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        format.setInteger(MediaFormat.KEY_BIT_RATE, channels == 1 ? 96_000 : 192_000);
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024);
        format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);

        MediaCodec encoder = MediaCodec.createEncoderByType("audio/mp4a-latm");
        MediaMuxer muxer = null;
        boolean encoderStarted = false;
        boolean muxerStarted = false;
        int muxerTrack = -1;
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            encoderStarted = true;
            muxer = new MediaMuxer(output.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;
            long framesQueued = 0L;
            int bytesPerFrame = channels * 2;
            byte[] pcmBuffer = new byte[1024 * bytesPerFrame];
            while (!outputDone) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled");
                int outputIndex = encoder.dequeueOutputBuffer(info, inputDone ? 10_000L : 0L);
                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (muxerStarted) throw new IOException("Encoder changed output format twice");
                    muxerTrack = muxer.addTrack(encoder.getOutputFormat());
                    muxer.start();
                    muxerStarted = true;
                } else if (outputIndex >= 0) {
                    ByteBuffer encoded = encoder.getOutputBuffer(outputIndex);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                    if (info.size > 0) {
                        if (!muxerStarted || encoded == null) throw new IOException("Encoder output format unavailable");
                        encoded.position(info.offset);
                        encoded.limit(info.offset + info.size);
                        muxer.writeSampleData(muxerTrack, encoded, info);
                    }
                    outputDone = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    encoder.releaseOutputBuffer(outputIndex, false);
                }

                if (!inputDone) {
                    int inputIndex = encoder.dequeueInputBuffer(10_000L);
                    if (inputIndex >= 0) {
                        ByteBuffer input = encoder.getInputBuffer(inputIndex);
                        if (input == null) throw new IOException("Encoder input buffer unavailable");
                        input.clear();
                        int capacity = Math.min(input.remaining(), pcmBuffer.length);
                        capacity -= capacity % bytesPerFrame;
                        int bytes = resampler.read(pcmBuffer, capacity);
                        long timeUs = framesQueued * 1_000_000L / sampleRate;
                        if (bytes <= 0) {
                            encoder.queueInputBuffer(inputIndex, 0, 0, timeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            input.put(pcmBuffer, 0, bytes);
                            framesQueued += bytes / bytesPerFrame;
                            encoder.queueInputBuffer(inputIndex, 0, bytes, timeUs, 0);
                        }
                    }
                }
            }
            if (!muxerStarted || muxerTrack < 0) throw new IOException("Encoder produced no audio stream");
            muxerStarted = false;
            muxer.stop();
        } finally {
            if (encoder != null) {
                try { if (encoderStarted) encoder.stop(); } catch (RuntimeException ignored) {}
                encoder.release();
            }
            if (muxer != null) {
                try { if (muxerStarted) muxer.stop(); } catch (RuntimeException ignored) {}
                muxer.release();
            }
        }
    }

    private static final class PcmInfo {
        final int sampleRate;
        final int channels;
        PcmInfo(int sampleRate, int channels) {
            this.sampleRate = sampleRate;
            this.channels = channels;
        }
    }

    // Two biquads form a fourth-order Butterworth low-pass. Filter before
    // skipping PCM frames so high-resolution recordings don't fold into the audible band.
    private static final class LowPass {
        private final double b0, a1, a2;
        private double z1, z2;

        LowPass(double step, double q) {
            double k = Math.tan(Math.PI * .45 / step);
            double norm = 1.0 / (1.0 + k / q + k * k);
            b0 = k * k * norm;
            a1 = 2 * (k * k - 1) * norm;
            a2 = (1 - k / q + k * k) * norm;
        }

        double filter(double sample) {
            double output = b0 * sample + z1;
            z1 = 2 * b0 * sample - a1 * output + z2;
            z2 = b0 * sample - a2 * output;
            return output;
        }
    }

    /** Change pitch along with duration, matching service playback parameters (speed, speed). */
    static final class PcmResampler {
        private final DataInputStream input;
        private final long inputFrames;
        private final int inputChannels;
        private final int outputChannels;
        private final double rate;
        private final long outputFrames;
        private final short[] left;
        private final short[] right;
        private final short[] sourceFrame;
        private final byte[] sourceBytes;
        private final LowPass[] filters;
        private long leftIndex;
        private long outputIndex;

        PcmResampler(DataInputStream input, long inputFrames, int inputChannels, double rate) throws IOException {
            this.input = input;
            this.inputFrames = inputFrames;
            this.inputChannels = inputChannels;
            this.outputChannels = inputChannels == 1 ? 1 : 2;
            this.rate = rate;
            this.outputFrames = Math.max(1L, Math.round(inputFrames / (double) rate));
            this.sourceBytes = new byte[inputChannels * 2];
            this.sourceFrame = new short[inputChannels];
            filters = rate > 1.0 ? new LowPass[2 * outputChannels] : null;
            if (filters != null) {
                for (int c = 0; c < outputChannels; c++) {
                    filters[2 * c] = new LowPass(rate, 0.5411961);
                    filters[2 * c + 1] = new LowPass(rate, 1.30656296);
                }
            }
            this.left = new short[outputChannels];
            this.right = new short[outputChannels];
            readFrameInto(left);
            if (inputFrames > 1) readFrameInto(right);
            else System.arraycopy(left, 0, right, 0, outputChannels);
            this.leftIndex = 0L;
        }

        int read(byte[] destination, int capacity) throws IOException {
            if (outputIndex >= outputFrames) return -1;
            int frameBytes = outputChannels * 2;
            int maxFrames = Math.max(0, capacity / frameBytes);
            int frameCount = (int) Math.min(outputFrames - outputIndex, maxFrames);
            if (frameCount <= 0) return 0;
            ByteBuffer out = ByteBuffer.wrap(destination, 0, frameCount * frameBytes).order(ByteOrder.LITTLE_ENDIAN);
            for (int frame = 0; frame < frameCount; frame++) {
                double sourcePosition = Math.min(inputFrames - 1.0, (outputIndex + frame) * rate);
                long wantedLeft = Math.min(inputFrames - 1L, (long) sourcePosition);
                while (leftIndex < wantedLeft) {
                    System.arraycopy(right, 0, left, 0, outputChannels);
                    leftIndex++;
                    if (leftIndex + 1L < inputFrames) {
                        readFrameInto(right);
                    } else {
                        System.arraycopy(left, 0, right, 0, outputChannels);
                    }
                }
                double fraction = sourcePosition - wantedLeft;
                for (int channel = 0; channel < outputChannels; channel++) {
                    double value = left[channel] + (right[channel] - left[channel]) * fraction;
                    out.putShort((short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(value))));
                }
            }
            outputIndex += frameCount;
            return frameCount * frameBytes;
        }

        private short sample(int channel, double value) {
            if (filters != null) value = filters[2 * channel + 1].filter(filters[2 * channel].filter(value));
            return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(value)));
        }

        private void readFrameInto(short[] destination) throws IOException {
            input.readFully(sourceBytes);
            for (int i = 0; i < inputChannels; i++) {
                int lo = sourceBytes[i * 2] & 0xff;
                int hi = sourceBytes[i * 2 + 1];
                sourceFrame[i] = (short) ((hi << 8) | lo);
            }
            if (inputChannels == 1) {
                destination[0] = sample(0, sourceFrame[0]);
                return;
            }
            double l = sourceFrame[0];
            double r = sourceFrame[1];
            if (inputChannels > 2) {
                l += sourceFrame[2] * 0.70710678;
                r += sourceFrame[2] * 0.70710678;
            }
            for (int c = 4; c < inputChannels; c++) {
                if ((c & 1) == 0) l += sourceFrame[c] * 0.70710678;
                else r += sourceFrame[c] * 0.70710678;
            }
            destination[0] = sample(0, l);
            destination[1] = sample(1, r);
        }
    }
}
