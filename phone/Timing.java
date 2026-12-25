package cn.qsd.probe;
class Timing {
 static String decide(long age,boolean invite,boolean state){
  if(age<0||age>3000)return "延迟或时钟异常，跳过";
  if(!state)return "状态已消失，跳过";
  if(!invite)return "仅状态保留，接听未知";
  return "实时候选，双通知仍在";
 }
}
