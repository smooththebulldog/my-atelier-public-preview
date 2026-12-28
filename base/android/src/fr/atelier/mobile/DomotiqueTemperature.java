package fr.atelier.mobile;
import java.util.Set;
final class DomotiqueTemperature{
 static String reading(Object raw,String unit,int scale,int min,int max){
  if(!(raw instanceof Number)||unit==null||!Set.of("℃","°C").contains(unit)||scale<0||scale>2||min>max)return null;
  try{
   int value=new java.math.BigDecimal(raw.toString()).intValueExact();
   if(value<min||value>max)return null;
   java.math.BigDecimal degrees=java.math.BigDecimal.valueOf(value,scale);
   if(degrees.compareTo(java.math.BigDecimal.valueOf(-100))<0||degrees.compareTo(java.math.BigDecimal.valueOf(150))>0)return null;
   return degrees.stripTrailingZeros().toPlainString().replace('.',',')+" °C";
  }catch(RuntimeException invalid){return null;}
 }
 static int target(int c,String unit,int scale,int min,int max,int step){
  if(c<10||c>28||!Set.of("℃","°C").contains(unit)||scale<0||scale>2||step<=0||min<0||max<min||max>10000)throw new IllegalArgumentException();
  int v=c*(scale==0?1:scale==1?10:100);if(v<min||v>max||(v-min)%step!=0)throw new IllegalArgumentException();return v;
 }
}
