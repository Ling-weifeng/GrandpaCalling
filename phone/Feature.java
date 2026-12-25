package cn.qsd.probe;
class Feature {
 static String tags(String s){
  if(s.trim().isEmpty())return "空";
  String out="";
  for(String t:new String[]{"语音","视频","通话","邀请","呼叫","来电","接听","接通","接收","拒绝","拒接","挂断","未接","取消","等待","聊天","结束","消息","音视频","通话中","忙线","接听中"})if(s.contains(t))out+=t+" ";
  return out.isEmpty()?"其他":out.trim();
 }
}
