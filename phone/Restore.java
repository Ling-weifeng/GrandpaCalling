package cn.qsd.probe;
import android.content.*;
public final class Restore extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent intent){
        String a=intent.getAction();
        if(!Intent.ACTION_BOOT_COMPLETED.equals(a)&&!Intent.ACTION_MY_PACKAGE_REPLACED.equals(a))return;
        SharedPreferences p=c.getSharedPreferences("test",0);
        if(ConnectionWatch.paired(p)&&p.getBoolean("run",false))TvService.connect(c);
    }
}

