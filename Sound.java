import javax.sound.sampled.*;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Retro sound effects made entirely in code - no audio files needed.
 * Each sound is built by generating a wave (square, sine, or noise) sample by sample.
 *
 * Use:  Sound.play(Sound.BLIP);
 * Press M in the game to mute / unmute.
 */
public class Sound {
    private static final float RATE = 22050; // samples per second
    private static final AudioFormat FORMAT = new AudioFormat(RATE, 16, 1, true, false);

    private static boolean enabled = true;
    private static boolean muted = false;

    // sounds play on background threads so the game never freezes
    private static final ExecutorService PLAYER = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "sound");
        t.setDaemon(true);
        return t;
    });

    private enum Wave { SQUARE, SINE, NOISE, TRIANGLE }

    // ===================== the game's sounds =====================
    public static final byte[] CLICK      = tone(Wave.SQUARE, 900, 900, 0.04, 0.25);
    public static final byte[] SELECT     = join(tone(Wave.SQUARE, 600, 600, 0.05, 0.25), tone(Wave.SQUARE, 900, 900, 0.07, 0.25));
    public static final byte[] BUZZ       = tone(Wave.SQUARE, 140, 110, 0.30, 0.35);
    public static final byte[] SOFT_BLIP  = tone(Wave.TRIANGLE, 300, 260, 0.08, 0.30);
    public static final byte[] FLIP       = join(tone(Wave.SINE, 900, 200, 0.25, 0.45), tone(Wave.SINE, 200, 1000, 0.30, 0.45));
    public static final byte[] CLUNK      = join(tone(Wave.NOISE, 0, 0, 0.05, 0.40), tone(Wave.SQUARE, 180, 90, 0.12, 0.35));
    public static final byte[] ALARM      = join(tone(Wave.SQUARE, 880, 880, 0.12, 0.30), tone(Wave.SQUARE, 660, 660, 0.12, 0.30),
                                                 tone(Wave.SQUARE, 880, 880, 0.12, 0.30), tone(Wave.SQUARE, 660, 660, 0.12, 0.30));
    public static final byte[] ZAP        = mix(tone(Wave.NOISE, 0, 0, 0.30, 0.35), tone(Wave.SQUARE, 1400, 100, 0.30, 0.30));
    public static final byte[] TELEPORT   = tone(Wave.SINE, 200, 1600, 0.35, 0.40);
    public static final byte[] UNLOCK     = join(tone(Wave.SQUARE, 523, 523, 0.09, 0.28), tone(Wave.SQUARE, 659, 659, 0.09, 0.28),
                                                 tone(Wave.SQUARE, 784, 784, 0.09, 0.28), tone(Wave.SQUARE, 1047, 1047, 0.25, 0.28));
    public static final byte[] CLEARED    = join(tone(Wave.TRIANGLE, 523, 523, 0.12, 0.45), tone(Wave.TRIANGLE, 784, 784, 0.12, 0.45),
                                                 tone(Wave.TRIANGLE, 659, 659, 0.12, 0.45), tone(Wave.TRIANGLE, 1047, 1047, 0.40, 0.45));
    public static final byte[] FAIL       = join(tone(Wave.SQUARE, 392, 392, 0.18, 0.30), tone(Wave.SQUARE, 349, 349, 0.18, 0.30),
                                                 tone(Wave.SQUARE, 311, 311, 0.18, 0.30), tone(Wave.SQUARE, 262, 200, 0.50, 0.30));
    public static final byte[] TICK       = tone(Wave.SQUARE, 1200, 1200, 0.03, 0.18);
    public static final byte[] TYPE       = tone(Wave.SQUARE, 1500, 1500, 0.015, 0.08);
    public static final byte[] BEEP       = tone(Wave.SQUARE, 1000, 1000, 0.08, 0.25);
    public static final byte[] WIN        = join(tone(Wave.SQUARE, 523, 523, 0.12, 0.30), tone(Wave.SQUARE, 523, 523, 0.12, 0.30),
                                                 tone(Wave.SQUARE, 523, 523, 0.12, 0.30), tone(Wave.SQUARE, 698, 698, 0.35, 0.30),
                                                 tone(Wave.SQUARE, 784, 784, 0.12, 0.30), tone(Wave.SQUARE, 1047, 1047, 0.60, 0.30));
    public static final byte[] GAME_OVER  = join(tone(Wave.TRIANGLE, 300, 300, 0.4, 0.5), tone(Wave.TRIANGLE, 250, 250, 0.4, 0.5),
                                                 tone(Wave.TRIANGLE, 200, 80, 1.0, 0.5));

    /** Correct-tile blips: 12 of them, each a bit higher, so the pitch rises as the door charges. */
    public static final byte[][] RISING_BLIPS = new byte[12][];
    static {
        for (int i = 0; i < RISING_BLIPS.length; i++) {
            double f = 500 * Math.pow(2, i / 12.0 * 1.5);
            RISING_BLIPS[i] = join(tone(Wave.SQUARE, f, f, 0.04, 0.25), tone(Wave.SQUARE, f * 1.5, f * 1.5, 0.06, 0.25));
        }
    }

    // ===================== playing =====================
    public static void play(byte[] sound) {
        if (!enabled || muted || sound == null) return;
        PLAYER.submit(() -> {
            try (SourceDataLine line = AudioSystem.getSourceDataLine(FORMAT)) {
                line.open(FORMAT);
                line.start();
                line.write(sound, 0, sound.length);
                line.drain();
            } catch (Exception e) {
                enabled = false; // no speakers / audio not available: just play silently
            }
        });
    }

    public static void toggleMute() { muted = !muted; }
    public static boolean isMuted()  { return muted; }

    // ===================== making sounds =====================
    /**
     * One sound: a wave that slides from freqStart to freqEnd (Hz) over 'seconds',
     * with a quick fade-in and a fade-out so it doesn't click.
     */
    private static byte[] tone(Wave wave, double freqStart, double freqEnd, double seconds, double volume) {
        int n = (int) (seconds * RATE);
        byte[] out = new byte[n * 2];
        double phase = 0;
        java.util.Random rand = new java.util.Random(42);
        for (int i = 0; i < n; i++) {
            double t = (double) i / n;                 // 0 -> 1 through the sound
            double freq = freqStart + (freqEnd - freqStart) * t;
            phase += 2 * Math.PI * freq / RATE;
            double v;
            switch (wave) {
                case SQUARE:   v = Math.sin(phase) >= 0 ? 1 : -1; break;
                case SINE:     v = Math.sin(phase); break;
                case TRIANGLE: v = 2 / Math.PI * Math.asin(Math.sin(phase)); break;
                default:       v = rand.nextDouble() * 2 - 1; // noise
            }
            double envelope = Math.min(1, i / (RATE * 0.005)) * Math.pow(1 - t, 1.5); // attack, then decay
            short sample = (short) (v * envelope * volume * 32767 * 0.6);
            out[i * 2] = (byte) (sample & 0xff);
            out[i * 2 + 1] = (byte) ((sample >> 8) & 0xff);
        }
        return out;
    }

    /** Plays sounds one after another. */
    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        for (byte[] p : parts) bos.write(p, 0, p.length);
        return bos.toByteArray();
    }

    /** Plays two sounds at the same time (adds the waves together). */
    private static byte[] mix(byte[] a, byte[] b) {
        byte[] out = new byte[Math.max(a.length, b.length)];
        for (int i = 0; i + 1 < out.length; i += 2) {
            int sa = i + 1 < a.length ? (short) ((a[i] & 0xff) | (a[i + 1] << 8)) : 0;
            int sb = i + 1 < b.length ? (short) ((b[i] & 0xff) | (b[i + 1] << 8)) : 0;
            int s = Math.max(-32768, Math.min(32767, sa + sb));
            out[i] = (byte) (s & 0xff);
            out[i + 1] = (byte) ((s >> 8) & 0xff);
        }
        return out;
    }
}
