package cn.qsd.probe;
import android.content.*;
import android.os.*;
import java.io.File;
import java.util.concurrent.*;
import org.json.JSONObject;

final class Link {
 static final ExecutorService queue=Executors.newSingleThreadExecutor();
 static final Handler ui=new Handler(Looper.getMainLooper());
 interface Reply {void done(String result);}
 static class Target {
  final SharedPreferences prefs;
  final String binding;
  final boolean speech;
  Target(SharedPreferences p){prefs=p;binding=ConnectionWatch.binding(p);speech=p.getBoolean("speech",true);}
  volatile String ended="";
  void sendFor(Context context,SharedPreferences prefs,String contact,String action,String id,String name,int type,Reply cb){
   String k="family."+contact+".";
   File photo=FamilyMedia.file(context,prefs.getString(k+"photo",""));
   File clip=speech?FamilyMedia.file(context,prefs.getString(k+"clip","")):null;
   dispatch(action,id,name,type,cb,photo,clip,prefs,prefs.getLong("generation",0));
  }
  void send(String action,String id,String name,int type,Reply cb){
   if("end".equals(action))ended=id;
   dispatch(action,id,name,type,cb,null,null,null,0);
  }
  void dispatch(String action,String id,String name,int type,Reply cb,File photo,File clip,SharedPreferences p,long generation){
   queue.execute(()->{
    String result="电视离线，正在自动重连";
    for(int i=0;i<2;i++){
     try{
      if(binding.isEmpty()||!binding.equals(ConnectionWatch.binding(prefs))){result="请先配对电视";break;}
      Transport.Session session=new Transport(binding).resolve(prefs.getString("host",""));
      ui.post(()->ConnectionWatch.received(binding,session));
      JSONObject packet=new JSONObject().put("action",action).put("id",id).put("name",name).put("type",type).put("speech",speech);
      if(photo!=null)packet.put("photo",FamilyMedia.data(photo,FamilyMedia.MAX_PHOTO));
      if(clip!=null)packet.put("clip",FamilyMedia.data(clip,FamilyMedia.MAX_CLIP));
      if(!binding.equals(ConnectionWatch.binding(prefs))||
         (p!=null&&(id.equals(ended)||!p.getBoolean("run",false)||generation!=p.getLong("generation",0)))){
       result="提醒已取消";break;
      }
      session.send("/event",packet.toString().getBytes("UTF-8"));
      result=session.ready?"电视已收到":"电视服务已收到，请打开电视页面";
      break;
     }catch(Transport.ErrorCode e){
      if(e.code==410){result="电视配对已失效";break;}
      result="电视返回 "+e.code;
     }catch(Exception ignored){}
    }
    final String r=result;ui.post(()->cb.done(r));
   });
  }
 }
}

