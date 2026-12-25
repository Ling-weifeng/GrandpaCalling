package cn.qsd.probe;
import java.io.*;

/** Six finite cycles of the bundled mono 16-bit little-endian alert. */
final class FinderTone {
    static final int RATE = 16000, SECONDS = 30, PERIOD = RATE * 5;
    static boolean eligible(boolean enabled, boolean running, int mode) {
        return enabled && running && (mode == 0 || mode == 1);
    }
    static boolean shouldRestore(int old, int current, int max, long age) {
        return old >= 0 && old < max && current == max && age >= 0 && age < 300000;
    }
    static short[] samples(InputStream in) throws IOException {
        byte[] cycle = new byte[PERIOD*2];
        new DataInputStream(in).readFully(cycle);
        short[] pcm = new short[RATE*SECONDS];
        for (int i=0; i<PERIOD; i++) {
            short value = (short)((cycle[i*2]&255) | (cycle[i*2+1]<<8));
            for (int at=i; at<pcm.length; at+=PERIOD) pcm[at] = value;
        }
        return pcm;
    }
}
