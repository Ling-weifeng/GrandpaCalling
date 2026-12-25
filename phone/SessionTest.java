package cn.qsd.probe;
class SessionTest {
 public static void main(String[] args){
  Pair p=new Pair();
  PairTest.post(p,6,0,true,false,"语音");
  assert PairTest.hit(PairTest.post(p,7,1,false,true,"语音"));
  Session s=new Session(0,6,7);
  p.remove(6);
  for(int t:new int[]{9005,9006,9093,9113}) {
   assert !PairTest.hit(PairTest.post(p,7,t,false,true,"语音"));
  }
  for(int t:new int[]{9525,15000,35000,42668}){
   assert s.closeReason(t,p.parts.get(7).allowed).isEmpty();
  }
  p.remove(7);
  assert s.closeReason(43469,p.parts.containsKey(7)).equals("状态撤下");
  assert s.closeReason(395,true).isEmpty();
  assert s.closeReason(60000,true).equals("超时");
  assert !Session.fresh(23570)&&Session.fresh(240);
  System.out.println("13 session checks passed");
 }
}
