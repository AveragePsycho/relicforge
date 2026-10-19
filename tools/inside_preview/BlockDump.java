import com.jams.relicforge.core.archivist.inside.*;
import java.io.*;
/** Ring one's blocks for tools/inside_preview/blocks_preview.py: the plan's fills in a box, one per line. Args: x0 x1 z0 z1 y0 y1 fresh|won out. */
public class BlockDump {
  public static void main(String[] a) throws Exception {
    int x0=Integer.parseInt(a[0]),x1=Integer.parseInt(a[1]),z0=Integer.parseInt(a[2]),z1=Integer.parseInt(a[3]),y0=Integer.parseInt(a[4]),y1=Integer.parseInt(a[5]);
    boolean won=a[6].equals("won");
    InsidePlan.View v = won ? new InsidePlan.View(){
      public boolean clean(int d){return true;} public boolean doorOpen(int d){return true;}
      public int battery(int d,int i){return i==0?3:i==1?1:2;} public boolean spawnerClean(int d,int i){return true;}
      public boolean eyeOpen(int d){return true;} public int well(int d,int i){return 1;} public boolean padLit(int d){return true;}
    } : InsidePlan.FRESH;
    try (PrintWriter w = new PrintWriter(new FileWriter(a[7]))) {
      InsidePlan.fill(x0,z0,x1-x0,z1-z0,y0,y1,v,(x,y,z,f,t)->{ if(f!=InsidePlan.Fill.HOLLOW) w.println(x+" "+y+" "+z+" "+f+" "+t);});
    }
  }
}
