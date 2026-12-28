package fr.atelier.mobile;
/** Exact bare wake gate; the separately recognized command is still required. */
final class SilentWakePolicy {
 static final String GRAMMAR="[\"ok dot\",\"okay dot\",\"ok dote\",\"okay dote\",\"ok doc\",\"okay doc\",\"ok docteur\",\"ok google\",\"okay google\",\"[unk]\"]";
 static boolean matches(String text,double first,double second){
  return matches(text,first,second,1);
 }
 static boolean matches(String text,double first,double second,int sensitivity){
  double threshold=sensitivity==0?0.25:sensitivity==2?0.50:0.30;
  if(text==null||!Double.isFinite(first)||!Double.isFinite(second)||first<threshold||second<threshold||first>1||second>1)return false;
  return text.equals("ok dot")||text.equals("okay dot")||text.equals("ok dote")||text.equals("okay dote");
 }
}
