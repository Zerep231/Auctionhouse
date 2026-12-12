package dev.ahs.gui;
public class PriceSmoke {
 public static void main(String[] args) {
  String[] bad = {"0","-1","1.5","1e9"," 1","2147483648","9999999999999999999999999","NaN","",null};
  for (String b:bad) if(GuiManager.parsePrice(b,Integer.MAX_VALUE)!=-1) throw new AssertionError(b);
  if(GuiManager.parsePrice("2147483647",Integer.MAX_VALUE)!=Integer.MAX_VALUE || GuiManager.parsePrice("101",100)!=-1 || GuiManager.parsePrice("100",100)!=100 || GuiManager.parsePrice("1",100)!=1) throw new AssertionError();
  System.out.println("14 price assertions passed");
 }
}