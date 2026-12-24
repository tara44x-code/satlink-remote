package com.satlink.remotepro;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/** Plays the PC sound (raw 16-bit mono PCM from /api/audio/stream). Direct connections only. */
public class AudioPlayer {
    public interface Listener { void onStopped(String error); }

    private volatile boolean running = false;
    private Thread thread;

    public boolean isRunning() { return running; }

    public void start(String baseUrl, String pin, Listener listener) {
        if (running) return;
        running = true;
        thread = new Thread(() -> {
            String error = null;
            AudioTrack track = null;
            HttpURLConnection c = null;
            try {
                String url = baseUrl + "/api/audio/stream?pin=" + URLEncoder.encode(Net.normalizePin(pin), "UTF-8");
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(4000);
                c.setReadTimeout(15000);
                c.setRequestProperty("X-SatLink-PIN", Net.normalizePin(pin));
                c.setRequestProperty("X-SatLink-Client", Net.CLIENT);
                int code = c.getResponseCode();
                if (code == 501) throw new Exception("برنامج الحاسبة ما بيه دعم الصوت. حدّثه لآخر نسخة.");
                if (code != 200) throw new Exception("HTTP " + code);
                int rate = 24000;
                try { rate = Integer.parseInt(c.getHeaderField("X-Audio-Rate")); } catch (Exception ignored) {}
                int minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(rate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(Math.max(minBuf * 2, rate / 5 * 2))
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build();
                track.play();
                InputStream in = c.getInputStream();
                byte[] buf = new byte[4096];
                int carry = -1;
                while (running) {
                    int n = in.read(buf);
                    if (n < 0) break;
                    // keep 16-bit samples aligned across reads
                    int off = 0;
                    if (carry >= 0) {
                        byte[] two = {(byte) carry, buf[0]};
                        track.write(two, 0, 2);
                        off = 1; carry = -1;
                    }
                    int len = n - off;
                    if ((len & 1) == 1) { carry = buf[n - 1] & 0xFF; len--; }
                    if (len > 0) track.write(buf, off, len);
                }
            } catch (Exception e) {
                if (running) error = Errors.friendly(e, baseUrl);
            } finally {
                try { if (track != null) { track.stop(); track.release(); } } catch (Exception ignored) {}
                try { if (c != null) c.disconnect(); } catch (Exception ignored) {}
                running = false;
                if (listener != null) listener.onStopped(error);
            }
        });
        thread.start();
    }

    public void stop() {
        running = false;
        if (thread != null) thread.interrupt();
    }
}
