import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.workshop.Matrix;
import com.jams.relicforge.core.workshop.Mold;
public class DumpProfiles {
    public static void main(String[] a) {
        StringBuilder b = new StringBuilder("{\"mold\":{");
        boolean first = true;
        for (ArtifactKind k : ArtifactKind.values()) {
            b.append(first ? "" : ",").append('"').append(k.name().toLowerCase()).append("\":").append(arr(Mold.profile(k)));
            first = false;
        }
        b.append("},\"matrix\":{");
        first = true;
        java.util.List<String> all = new java.util.ArrayList<>(Matrix.LEANS);
        all.add(Matrix.BLANK); all.add(Matrix.SUNDRY);
        for (String l : all) {
            b.append(first ? "" : ",").append('"').append(l).append("\":").append(arr(Matrix.profile(l)));
            first = false;
        }
        System.out.println(b.append("}}"));
    }
    static String arr(double[] d) {
        StringBuilder s = new StringBuilder("[");
        for (int i = 0; i < d.length; i++) s.append(i == 0 ? "" : ",").append(Math.round(d[i] * 1000) / 1000.0);
        return s.append("]").toString();
    }
}
