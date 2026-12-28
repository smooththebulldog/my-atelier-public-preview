package fr.atelier.mobile;
final class DeliveryProgressTest{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  check(DeliveryProgress.percent(0,0,false)==0);
  check(DeliveryProgress.percent(0,0,true)==100);
  check(DeliveryProgress.percent(50,100,false)==50);
  check(DeliveryProgress.percent(100,100,false)==99);
  check(DeliveryProgress.percent(100,100,true)==100);
  check(DeliveryProgress.percent(999,100,false)==99);
  check(DeliveryProgress.rate(1048576,1000)==1048576);
  check(DeliveryProgress.rate(123,0)==0);
  check(DeliveryProgress.describe("verified_download","test.pdf",100,100,1000).contains("100 %"));
  check(DeliveryProgress.describe("reception_refusee","test.pdf",0,100,1000).contains("refusée"));
  System.out.println("10 delivery progress checks passed");
 }
}
