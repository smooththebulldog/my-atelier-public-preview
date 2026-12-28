package fr.atelier.mobile;
public final class DomotiqueTemperatureTest{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  check(DomotiqueTemperature.target(21,"℃",1,50,300,5)==210);
  check(DomotiqueTemperature.target(21,"°C",0,10,28,1)==21);
  for(String u:new String[]{"°F","","unknown"})try{DomotiqueTemperature.target(21,u,0,10,28,1);throw new AssertionError();}catch(IllegalArgumentException expected){}
  try{DomotiqueTemperature.target(29,"℃",1,50,300,5);throw new AssertionError();}catch(IllegalArgumentException expected){}
  try{DomotiqueTemperature.target(21,"℃",1,50,200,5);throw new AssertionError();}catch(IllegalArgumentException expected){}
  System.out.println("DomotiqueTemperatureTest OK");
 }
}
