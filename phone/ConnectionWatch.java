package cn.qsd.probe;

import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.SystemClock;
import java.util.concurrent.*;

/** All lifecycle changes and status writes occur on the main thread. No continuous wake lock. */
final class ConnectionWatch {
    static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static ConnectionWatch live;
    private static boolean visible;
    private final TvService service;
    private final SharedPreferences prefs;
    private ConnectivityManager cm;
    private boolean busy,again,revoked;
    private long lastOk=-1;
    private String text="正在连接电视…";
    private final Runnable tick=this::poll;
    private final ConnectivityManager.NetworkCallback callback=new ConnectivityManager.NetworkCallback(){
        public void onAvailable(Network network){changed();}
        public void onLost(Network network){changed();}
        void changed(){Link.ui.post(()->{
            if(live==ConnectionWatch.this){
                lastOk=-1;text="网络变化 · 正在重连";
                poll();
            }
        });}
    };
    ConnectionWatch(TvService s){
        service=s;
        prefs=s.getSharedPreferences("test",0);
    }
    static String binding(SharedPreferences p){return p.getString("binding","");}
    static boolean paired(SharedPreferences p){return !binding(p).isEmpty();}
    static String label(SharedPreferences p){
        if(!paired(p))return "电视未配对";
        if(!p.getBoolean("run",false))return "已配对 · 同步暂停";
        if(live==null)return "已配对 · 等待同步服务";
        if(live.lastOk>=0&&SystemClock.elapsedRealtime()-live.lastOk>25000)return "正在重新确认电视状态…";
        return live.text;
    }
    static void visible(boolean v){visible=v;if(v&&live!=null)live.poll();}
    static void wake(){if(live!=null)live.poll();}
    void start(){
        if(live!=this){
            live=this;
            try{
                cm=service.getSystemService(ConnectivityManager.class);
                cm.registerDefaultNetworkCallback(callback);
            }catch(RuntimeException ignored){cm=null;}
        }
        poll();
    }
    void stop(){
        if(live==this)live=null;
        Link.ui.removeCallbacks(tick);
        if(cm!=null)try{cm.unregisterNetworkCallback(callback);}catch(RuntimeException ignored){}
        cm=null;
    }
    private void poll(){
        Link.ui.removeCallbacks(tick);
        if(live!=this||!prefs.getBoolean("run",false)||!paired(prefs))return;
        if(busy){again=true;return;}
        busy=true;
        String key=binding(prefs),host=prefs.getString("host","");
        worker.execute(()->{
            Transport.Session result=null;
            boolean removed=false;
            try{result=new Transport(key).resolve(host);}
            catch(Transport.ErrorCode e){removed=e.code==410;}
            catch(Exception ignored){}
            Transport.Session session=result;
            boolean rejected=removed;
            Link.ui.post(()->{
                busy=false;
                if(live!=this||!key.equals(binding(prefs))||!prefs.getBoolean("run",false))return;
                if(session!=null)success(session);
                else{
                    if(lastOk>=0)Standby.record(service,"电视连接中断 · 自动重试");
                    lastOk=-1;
                    revoked=rejected;
                    text=revoked?"电视配对已失效 · 请解除后重新配对":"电视离线 · 正在自动重连";
                }
                Link.ui.postDelayed(tick,again?100:visible?4000:session!=null?18000:10000);
                again=false;
            });
        });
    }
    static void received(String key,Transport.Session session){
        if(live!=null&&key.equals(binding(live.prefs))&&live.prefs.getBoolean("run",false))live.success(session);
    }
    private void success(Transport.Session s){
        boolean changed=!s.host.equals(prefs.getString("host",""));
        if(changed)prefs.edit().putString("host",s.host).apply();
        if(changed||lastOk<0)Standby.record(service,changed?"已找到电视新地址 · 自动重连成功":"已连接配对电视");
        lastOk=SystemClock.elapsedRealtime();
        revoked=false;
        text=s.ready?"电视在线 · "+s.host:"服务在线 · 电视页面未打开";
    }
}

