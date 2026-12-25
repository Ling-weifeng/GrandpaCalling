package cn.qsd.probe;
import java.util.*;
final class Pair {
 static final class Part {
  int kind,type,user; long time; boolean allowed; String channel;
  Part(int k,int t,int u,long ms,boolean ok,String c){kind=k;type=t;user=u;time=ms;allowed=ok;channel=c;}
 }
 final Map<Integer,Part> parts=new HashMap<>();
 String current="";
 String remove(int id){parts.remove(id);return evaluate();}
 String post(int id,long ms,int user,String channel,boolean allowed,boolean call,boolean full,boolean ongoing,boolean uncategorized,boolean group,String body){
  boolean voice=body.contains("语音"), video=body.contains("视频");
  int type=voice==video?0:voice?1:2;
  int k=0;
  if(!group&&ongoing&&type!=0&&body.contains("通话")){
   if(call&&full&&body.contains("邀请"))k=1;
   else if(uncategorized&&!full&&body.contains("通话中")&&!body.contains("邀请"))k=2;
  }
  Part prev=parts.get(id);
  if(k==0)parts.remove(id);
  else {
   if(prev!=null&&prev.kind==k&&prev.type==type&&prev.user==user)ms=prev.time;
   parts.put(id,new Part(k,type,user,ms,allowed,channel));
  }
  String change=evaluate();
  if(!change.isEmpty())return change;
  if(!current.isEmpty())return "候选持续";
  return k==1?"检测到邀请":k==2?(allowed?"检测到名单内状态":"状态标题未匹配"):"忽略";
 }
 String evaluate(){
  String next="";
  if(parts.size()==2){
   int a=-1,b=-1;
   for(int id:parts.keySet())if(parts.get(id).kind==1)a=id;else b=id;
   if(a>=0&&b>=0){
    Part x=parts.get(a),y=parts.get(b);
    if(y.allowed&&x.user==y.user&&x.type==y.type&&!Objects.equals(x.channel,y.channel)&&Math.abs(x.time-y.time)<=2000)
     next=(x.type==1?"微信语音":"微信视频")+" #"+a+" + #"+b;
   }
  }
  if(current.equals(next))return "";
  current=next;
  return next.isEmpty()?"候选结束":"配对命中 · "+next;
 }
}
