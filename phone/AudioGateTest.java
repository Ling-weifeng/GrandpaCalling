package cn.qsd.probe;

public final class AudioGateTest {
    static int checks;
    static void check(boolean b) {
        if (!b) throw new AssertionError("Audio check " + (checks + 1));
        checks++;
    }
    static AudioGate.Sample s(long t, int m, int i, int v, int r) {
        return new AudioGate.Sample(t,t,1,m,i,v,r,"");
    }
    static boolean strong(AudioGate g, long t) { return g.accept(s(t,3,1,1,0), t+1, false); }
    static AudioGate ready() {
        AudioGate g = new AudioGate();
        check(!g.accept(s(0,0,0,0,0),1,false));
        return g;
    }
    public static void main(String[] args) {
        // Only observed points are replayed. There is no interpolation across the 16 s stall.
        AudioGate g = ready();
        check(!g.accept(s(10542,0,0,0,1),10543,false));
        check(!g.accept(s(10822,0,0,0,0),10823,false));
        check(!g.accept(s(12624,0,0,0,0),12625,false));
        check(!g.accept(s(29410,0,0,0,0),29411,false));
        System.out.println("First trace: no evidence of answer in readable samples");
        g = ready();
        check(!g.accept(s(10702,0,0,0,0),10703,false));
        check(!g.accept(s(11605,3,0,0,0),11606,false));
        check(!strong(g,12206));
        check(strong(g,12806));
        System.out.println("Second trace: conditional decision at +12806 ms, 600 ms after first full evidence");
        g = new AudioGate();
        check(!strong(g,0)); check(!strong(g,400)); // earlier independent call
        for(int[] mismatch : new int[][]{{3,1,0,0},{3,0,1,0},{0,1,1,0},{3,1,1,1},{3,-1,1,0},{3,1,-1,-1},{-1,1,1,0},{3,1,1,-1}}) {
            g = ready();
            check(!strong(g,100));
            check(!g.accept(s(400,mismatch[0],mismatch[1],mismatch[2],mismatch[3]),401,false));
            check(!strong(g,510));
        }
        g = ready();
        check(!strong(g,1530)); check(!strong(g,1849)); check(strong(g,1850));
        g = ready();
        check(!strong(g,1000)); check(!strong(g,39875)); check(strong(g,40200));
        g = ready();
        check(!strong(g,1000)); check(!g.accept(s(1400,3,1,1,0),39000,false));
        check(!strong(g,39050)); check(strong(g,39400));
        g = ready();
        check(!strong(g,1000)); check(!g.accept(s(1400,3,1,1,0),1400,true));
        check(!strong(g,1530)); check(strong(g,1900));
        g = ready();
        check(!strong(g,1000)); g.interrupt(); check(!strong(g,1400));
        check(!g.accept(s(1400,3,1,1,0),1670,false)); // repeated time
        check(!strong(g,1910));
        System.out.println(checks + " audio gate checks passed");
    }
}
