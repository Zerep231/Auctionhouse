package dev.ahs.gui;
import java.util.*;
import dev.ahs.model.*;
public class SortSmoke {
 static Listing offer(int n,int price,String currency) { return new Listing(n,UUID.randomUUID(),"test",null,currency,price,0,10,ListingStatus.ACTIVE,null); }
 public static void main(String[] ignored) {
 var items=List.of(offer(1,3,"d"),offer(2,2,"d"),offer(3,3,"d"),offer(4,3,"e"));
 var groups=GuiManager.groupListings(items,true);
 if(groups.size()!=3 || groups.get(0).size()!=2 || groups.get(0).getLast().id()!=3 || GuiManager.groupListings(items,false).size()!=4) throw new AssertionError();
 if(BrowseSort.NEWEST.next()!=BrowseSort.OLDEST || BrowseSort.OLDEST.next()!=BrowseSort.PRICE_ASC || BrowseSort.PRICE_ASC.next()!=BrowseSort.PRICE_DESC || BrowseSort.PRICE_DESC.next()!=BrowseSort.NEWEST) throw new AssertionError();
 System.out.println("OK: sort cycle, group order, currency and price boundaries, grouping off.");
 }
}
