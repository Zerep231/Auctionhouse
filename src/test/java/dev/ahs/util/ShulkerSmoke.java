package dev.ahs.util;

import java.util.*;

public class ShulkerSmoke {
    public static void main(String[] args) {
        if (!ShulkerContents.isBoxName("SHULKER_BOX") || !ShulkerContents.isBoxName("LIGHT_BLUE_SHULKER_BOX")
                || ShulkerContents.isBoxName("SHULKER_SHELL")) throw new AssertionError("box types");
        for (int n=0; n<=27; n++) {
            List<int[]> source=new ArrayList<>();
            for (int i=0;i<n;i++) source.add(i%3==1?null:new int[]{i});
            int[][] result=new int[27][];
            ShulkerContents.copySlots(source,result,int[]::clone);
            for (int i=0;i<27;i++) {
                if (i>=n || i%3==1) { if (result[i]!=null) throw new AssertionError("gap"); }
                else {
                    if (result[i][0]!=i) throw new AssertionError("order");
                    result[i][0]=-1;
                    if (source.get(i)[0]!=i) throw new AssertionError("shared reference");
                }
            }
        }
        try {
            ShulkerContents.copySlots(Collections.nCopies(28,1),new Integer[27],v->v);
            throw new AssertionError("oversized container");
        } catch (IllegalArgumentException expected) {}
        System.out.println("PASS shulker types, slot order, gaps, clone isolation and size limit");
    }
}
