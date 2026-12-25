package cn.qsd.probe;
import java.util.*;
public final class Rule {
 static final String WX="com.tencent.mm";
 static int match(String pkg,String title,String body,Set<String> names,boolean call,boolean full,boolean group){
  if(!WX.equals(pkg)||group||(!call&&!full)||title.isEmpty()||!names.contains(title)) return 0;
  for(int i=1;i<=2;i++){
   String type=i==1?"语音":"视频";
   for(String s:new String[]{"邀请你"+type+"通话","邀请你进行"+type+"通话","邀请你进行"+type+"聊天","邀请你"+type+"聊天"})
    if(body.equals(s)||body.equals(title+s)||body.equals(title+" "+s))return i;
  }
  return 0;
 }
}
