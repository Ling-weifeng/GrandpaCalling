package cn.qsd.probe;
import java.io.*;
public final class FinderTest {
    public static void main(String[] args) throws IOException {
        for (int mode=-1; mode<=3; mode++) {
            assert FinderTone.eligible(true,true,mode) == (mode==0 || mode==1);
            assert !FinderTone.eligible(false,true,mode);
            assert !FinderTone.eligible(true,false,mode);
        }
        assert FinderTone.shouldRestore(0,7,7,30000);
        assert FinderTone.shouldRestore(3,7,7,1000);
        assert !FinderTone.shouldRestore(3,4,7,30000);
        assert !FinderTone.shouldRestore(3,7,7,400000);
        assert !FinderTone.shouldRestore(7,7,7,0);
        try (InputStream in = new FileInputStream("res/raw/finder_alert.pcm")) {
            short[] pcm = FinderTone.samples(in);
            assert pcm.length == 30*FinderTone.RATE && in.read()==-1;
            int peak=0;
            for(int i=0;i<pcm.length;i++){
                assert pcm[i]==pcm[i%FinderTone.PERIOD];
                peak=Math.max(peak,Math.abs((int)pcm[i]));
            }
            assert peak > 24000 && peak < 32767;
        }
        System.out.println("Finder mode, restore, manual override, timeout and PCM loop checks passed");
    }
}
