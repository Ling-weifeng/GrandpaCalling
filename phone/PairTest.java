package cn.qsd.probe;
class PairTest {
 static String post(Pair p,int id,long t,boolean invite,boolean ok,String type){
  return p.post(id,t,0,invite?"a":"b",ok,invite,invite,true,!invite,false,invite?"邀请你"+type+"通话":type+"通话中");
 }
 static int count;
 static void check(boolean ok){if(!ok)throw new AssertionError(count);count++;}
 static boolean hit(String s){return s.startsWith("配对命中");}
 public static void main(String[] args){
  Pair p=new Pair();
  check(!hit(p.post(1,0,0,"c",true,false,false,false,false,false,"你好")));
  p.remove(1);
  check(!hit(post(p,2,27000,true,false,"语音")));
  check(hit(post(p,3,27200,false,true,"语音")));
  check(!hit(post(p,3,27500,false,true,"语音")));
  check(p.remove(2).equals("候选结束"));
  check(p.remove(3).isEmpty());
  check(!hit(p.post(4,40000,0,"c",true,false,false,false,false,false,"语音通话")));
  p=new Pair();post(p,1,0,false,true,"视频");check(hit(post(p,2,20,true,false,"视频")));
  p=new Pair();post(p,1,0,true,false,"语音");
  check(!hit(post(p,2,50,false,false,"语音")));
  check(!hit(post(p,2,60,false,true,"视频")));
  check(!hit(post(p,2,3000,false,true,"语音")));
  p=new Pair();post(p,1,0,true,false,"语音");
  check(!hit(p.post(2,20,1,"b",true,false,false,true,true,false,"语音通话中")));
  check(!hit(p.post(2,20,0,"a",true,false,false,true,true,false,"语音通话中")));
  check(!hit(p.post(2,20,0,"b",true,false,false,true,true,true,"语音通话中")));
  post(p,3,50,true,false,"语音");check(!hit(post(p,2,100,false,true,"语音")));
  System.out.println(count+" pairing checks passed");
 }
}
