package cn.qsd.probe;

import java.util.ArrayList;
import java.util.List;
import static cn.qsd.probe.PhoneRinger.*;

public final class PhoneTest implements PhoneRinger.Sink {
    // Construct synthetic inputs for local parsing only. Never dial these values.
    private static final String NUMBER = "138" + "1234" + "5678";
    private static final PhoneBook BOOK = PhoneBook.parse(NUMBER+"=孙子\n010-12345678=女儿\n+1 (202) 555-0100=儿子");
    private static int checks;
    private final List<String> events = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    public void start(String alias,String number) { events.add(alias); }
    public void extend(){events.add("extend");}
    public void end(String why) { events.add("end"); }
    public void note(String why) { notes.add(why); }
    private static void check(boolean ok) { if (!ok) throw new AssertionError("phone check " + (checks+1)); checks++; }
    private static void invalid(String data) {
        try { PhoneBook.parse(data); throw new AssertionError("Invalid contact accepted"); }
        catch (IllegalArgumentException good) { check(!good.getMessage().contains(NUMBER)); }
    }
    private void expect(String expected) {
        String text = String.join(",",events);
        if (!expected.equals(text)) throw new AssertionError("Expected " + expected + " got " + text);
        check(!text.contains(NUMBER) && !notes.toString().contains(NUMBER));
    }
    private PhoneRinger begin(boolean role) {
        events.clear(); notes.clear();
        return new PhoneRinger(BOOK,role,this);
    }

    private void numbers() {
        check(BOOK.size()==3 && BOOK.first().equals("孙子"));
        check(PhoneBook.parse("\n ").first()==null);
        check(PhoneBook.parse(" 138 1234 5678 ＝ 儿子 \r\n").first().equals("儿子"));
        for (String s:new String[]{NUMBER,"+86 138-1234-5678","0086 (138)12345678","86"+NUMBER,
                "＋８６　１３８" + "１２３４５６７８","138‑1234‑5678"})
            check("孙子".equals(BOOK.lookup(s)));
        for (String s:new String[]{"(010) 12345678","+86 10-12345678","0086 010 12345678"})
            check("女儿".equals(BOOK.lookup(s)));
        check("儿子".equals(BOOK.lookup("001"+"2025550100")));
        for (String s:new String[]{null,""," ","PRIVATE","anonymous",NUMBER.substring(0,10)+"9","138****5678","12345678",
                "+1"+NUMBER,"+852"+NUMBER,"010"+NUMBER,"**"+NUMBER,NUMBER+";11","sip:"+NUMBER,"abc"+NUMBER,
                "#31#"+NUMBER,"*86"+NUMBER,NUMBER+"x","110","0","孙子"})
            check(BOOK.lookup(s)==null);
        for (String s:new String[]{NUMBER,NUMBER+"=",NUMBER+"=孙=子","=孙子","123=亲人","138****5678=孙子",
                NUMBER+"=孙子\n+86"+NUMBER+"=另一个人",NUMBER+"="+NUMBER,NUMBER+"=１３８" + "１２３４５６７８",
                NUMBER+"=12345678901234567",NUMBER+"=138 1234 5678"})
            invalid(s);
    }

    private void direct() {
        for (boolean numberFirst:new boolean[]{true,false}) {
            for (int end:new int[]{IDLE,OFFHOOK}) {
                PhoneRinger r=begin(false);
                r.broadcast(0,RINGING,numberFirst?NUMBER:null);
                check(r.poll(0,RINGING));
                expect(numberFirst?"孙子":"");
                r.broadcast(5,RINGING,numberFirst?"":"+86"+NUMBER);
                r.poll(5,RINGING);
                r.broadcast(6,RINGING,NUMBER); r.poll(6,RINGING);
                expect("孙子");
                r.broadcast(100,end,null); r.broadcast(102,end,NUMBER);
                r.broadcast(110,IDLE,null);
                check(!r.poll(120,IDLE));
                expect("孙子,end");
                r.broadcast(200,RINGING,NUMBER); r.poll(200,RINGING);
                r.close("settings");
                expect("孙子,end,孙子,end");
            }
        }
        for (String hidden:new String[]{"",null,"153"+"00001234","12345678","PRIVATE","138****5678"}) {
            PhoneRinger r=begin(false);
            r.broadcast(0,RINGING,hidden); r.poll(0,RINGING);
            r.poll(1200,RINGING); r.broadcast(5000,IDLE,null);
            expect(""); check(notes.size()==1);
            check(r.nextCheck()==350);
        }
        PhoneRinger r=begin(false);
        r.screened(0,NUMBER); r.poll(1,RINGING);
        r.broadcast(4,OFFHOOK,NUMBER); r.poll(5,OFFHOOK); // Outbound
        r.broadcast(6,IDLE,null); r.poll(6,IDLE);
        expect("");
        r.broadcast(10,RINGING,NUMBER); r.poll(10,IDLE); // late after hangup
        check(!r.poll(1200,IDLE)); expect("");
        r.broadcast(1500,RINGING,null); r.poll(1510,RINGING); // Never inherit the last ID
        expect("");
        r.broadcast(1800,RINGING,NUMBER); r.poll(1810,RINGING);
        r.broadcast(1900,RINGING,"010"+"12345678"); r.poll(1910,RINGING); // ambiguous
        r.broadcast(2000,RINGING,NUMBER); r.poll(2001,RINGING);
        expect("孙子,end");
        r=begin(false);
        r.broadcast(0,RINGING,NUMBER); r.poll(0,UNKNOWN);
        expect("孙子"); check(r.poll(250,OFFHOOK)); check(!r.poll(1250,OFFHOOK));
        expect("孙子,end");
        r=begin(false);
        r.broadcast(100,RINGING,NUMBER); r.poll(100,RINGING);
        check(!r.poll(100+LIMIT,RINGING));
        r.close("pause"); expect("孙子,end");
        r=begin(false);
        r.broadcast(0,RINGING,NUMBER);r.poll(0,RINGING);
        check(r.poll(50100,RINGING));check(r.poll(55100,RINGING));check(r.poll(61000,RINGING));
        expect("孙子,extend,extend,extend");
        r.broadcast(62000,OFFHOOK,null);
        expect("孙子,extend,extend,extend,end");
        r=begin(false);
        r.broadcast(0,RINGING,NUMBER);r.poll(0,RINGING);
        check(r.poll(51000,UNKNOWN));check(!r.poll(60000,UNKNOWN));expect("孙子,end");
    }

    private void role() {
        PhoneRinger r=begin(true);
        r.screened(0,NUMBER); check(r.poll(1,IDLE)); expect("");
        r.broadcast(50,RINGING,null); r.poll(51,RINGING);
        r.broadcast(53,RINGING,null); r.poll(54,RINGING); expect("孙子");
        r.broadcast(600,OFFHOOK,null); expect("孙子,end");
        r=begin(true);
        r.broadcast(0,RINGING,NUMBER); r.poll(0,RINGING); expect("");
        r.screened(10,"+86 10 12345678"); r.poll(11,RINGING);
        r.broadcast(200,IDLE,null); expect("女儿,end");
        r=begin(true);
        r.screened(0,NUMBER); r.poll(0,IDLE);
        r.broadcast(100,IDLE,null);
        r.broadcast(150,RINGING,null); r.poll(150,RINGING); expect("");
        r=begin(true);
        r.screened(0,NUMBER); r.poll(0,IDLE);
        check(!r.poll(SCREEN_WAIT+1,IDLE));
        r.broadcast(SCREEN_WAIT+20,RINGING,null); r.poll(SCREEN_WAIT+21,RINGING); expect("");
        r=begin(true);
        r.screened(0,"139"+NUMBER.substring(3)); r.poll(100,RINGING); expect("");
        r.broadcast(200,IDLE,null);
        r.screened(210,NUMBER); r.poll(211,RINGING); expect("孙子");
        r.close("pause"); r.close("destroy"); expect("孙子,end");
    }

    public static void main(String[] args) {
        PhoneTest test = new PhoneTest();
        test.numbers(); test.direct(); test.role();
        System.out.println(checks+" phone number and ringing checks passed");
    }
}
