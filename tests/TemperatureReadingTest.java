package fr.atelier.mobile;
public final class TemperatureReadingTest {
 public static void main(String[] args) {
  check("17,1 °C".equals(DomotiqueTemperature.reading(171,"℃",1,-100,500)));
  check("20 °C".equals(DomotiqueTemperature.reading(200,"°C",1,-100,500)));
  check("-2,5 °C".equals(DomotiqueTemperature.reading(-250,"°C",2,-500,5000)));
  check(DomotiqueTemperature.reading(171,"°F",1,-100,500)==null);
  check(DomotiqueTemperature.reading(171,"℃",-1,-100,500)==null);
  check(DomotiqueTemperature.reading(171.5,"℃",1,-100,500)==null);
  check(DomotiqueTemperature.reading(171,"℃",1,-100,100)==null);
  check(DomotiqueTemperature.reading("171","℃",1,-100,500)==null);
  System.out.println("TemperatureReadingTest OK");
 }
 static void check(boolean b){if(!b)throw new AssertionError();}
}
