import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import static java.lang.Math.*;

// Run from the project root: java scripts/BakeWood.java
// All three orthogonal cuts sample the same solid. Distances in the reference blank are mm.
class BakeWood {
    static final int N = 1536, END = 304, BAND = 288, WIDTH = 768, PAD = 6;
    static final double LEN = 36 * (2.45 + .65 * .4 / .7);
    static double unit(int p, int length) {
        return max(0, min(1, (p - PAD) / (length - 2.0 * PAD - 1)));
    }
    static double hash(int x, int y) {
        int h = x*0x1f1f1f1f ^ y*0x71ab235d;
        h = (h ^ h>>>16)*0x45d9f3b;
        return ((h ^ h>>>16)&65535)/65536.;
    }
    static int byteValue(double value) { return min(255, max(0, (int)round(value))); }
    static int rgb(double r, double g, double b) {
        return byteValue(r) << 16 | byteValue(g) << 8 | byteValue(b);
    }
    static int[] source(String wood, String layer) throws Exception {
        var src = ImageIO.read(new File("scripts/wood/" + wood + "_" + layer + ".jpg"));
        if (src.getWidth() != 1024 || src.getHeight() != 1024) throw new IllegalArgumentException(layer);
        return src.getRGB(0, 0, 1024, 1024, null, 0, 1024);
    }
    static void bake(String wood, double heartA, double heartB, double pitch, double contrast) throws Exception {
        var albedo = source(wood, "Diffuse");
        var relief = source(wood, "nor_gl");
        var gloss = source(wood, "Rough");
        var diffuse = new BufferedImage(N, N, BufferedImage.TYPE_INT_RGB);
        var normal = new BufferedImage(N/2, N/2, BufferedImage.TYPE_INT_RGB);
        var rough = new BufferedImage(N/2, N/2, BufferedImage.TYPE_INT_RGB);
        for (int y=0; y<N; y++) for (int x=0; x<N; x++) {
            int row = N-1-y, band = row/BAND*2+x/WIDTH;
            boolean end = row >= 4*BAND;
            double s, a, b;
            if (end) {
                int plane = min(4, x/END);
                s = plane==4 ? LEN : 12*plane;
                a = unit(x-plane*END, END)*36;
                b = unit(row-4*BAND, N-4*BAND)*36;
            } else {
                s = unit(x%WIDTH, WIDTH)*LEN;
                double cross = unit(row%BAND, BAND)*36;
                a = band<4 ? cross : (band-4)*12;
                b = band<4 ? band*12 : cross;
            }
            // A meandering pith gives flat-sawn arches, quarter-sawn stripes and matching end rings.
            double da = a-heartA - .85*sin(.041*s+.4) - .16*sin(.137*s);
            double db = b-heartB - 1.3*cos(.049*s-.5) - .55*sin(.084*s+.3);
            double theta = atan2(db, da);
            double r = sqrt(da*da + db*db*.93) + .19*sin(theta*8) + .085*sin(theta*23);
            double ring = (r + .38*sin(r*.43) + .08*sin(r*1.53) + .025*sin(s*.42+theta*8))/pitch;
            double phase = ring-floor(ring);
            double late = exp(-pow((phase-.78)/.115, 2));
            double radial = .54*sin(r*12) + .23*cos(r*45+theta*15) + .16*sin(r*71-.09*s);
            // Photo fibres, roughness and pores all follow that radial coordinate.
            int tx = (int)(s*8.1+theta*29+199)&1023;
            int ty = (int)(r*10.5+theta*27+1.4*sin(s*.12+r*.28))&1023;
            int index = ty*1024+tx;
            int color = albedo[index], n = relief[index], roughness = gloss[index]&255;
            // Sparse vessels run along the same warped log axis on every cut.
            double u = da*1.24 + .13*sin(db*1.7+s*.042);
            double v = db*1.24 + .10*cos(da*.91+s*.073);
            int iu = (int)floor(u), iv = (int)floor(v);
            double seed = hash(iu,iv);
            double du = u-iu-.25-.5*seed, dv = v-iv-.25-.5*hash(iv,iu);
            double pore = exp(-(du*du+dv*dv)*64) * (.44+.56*cos(s*.77+seed*93));
            pore = max(0,pore) * (wood.equals("maple") ? .31 : .88);
            double pores = max(0, (roughness-165)/110.0);
            double value = 1+contrast*(.060-.163*late+.034*radial+.030*cos(r*1.4)-.072*pores-.38*pore);
            double mean = wood.equals("maple") ? 210 : wood.equals("rosewood") ? 115 : 97;
            double grain = ((color>>8&255)-mean)*.52;
            diffuse.setRGB(x,y,rgb(((color>>16&255)+grain)*value,
                ((color>>8&255)+grain)*value,((color&255)+grain)*value));
            if ((x&1)==0 && (y&1)==0) {
                double slope = (phase-.78)*late*184;
                double ax = (n>>16&255)-128, ay = (n>>8&255)-128;
                double dA = da/r, dB = db/r;
                double nx = end ? ax*.35+slope*dA-du*pore*280 : ax*.8;
                double ny = end ? ay*.35+slope*dB-dv*pore*280 :
                    (ay+slope)*(band<4 ? dA : dB) - (band<4 ? du : dv)*pore*320;
                normal.setRGB(x/2,y/2,rgb(128+nx,128+ny,255));
                double k = min(239,max(159,128+.31*roughness+24*late+34*pore+(end?19:0)));
                rough.setRGB(x/2,y/2,rgb(k,k,k));
            }
        }
        String base = "app/src/main/assets/wood/"+wood+"_";
        ImageIO.write(diffuse,"png",new File(base+"Diffuse.png"));
        ImageIO.write(normal,"png",new File(base+"nor_gl.png"));
        ImageIO.write(rough,"png",new File(base+"Rough.png"));
        // Verify both ends against all eight side cuts in the saved texture.
        var atlas = ImageIO.read(new File(base+"Diffuse.png"));
        int samples=0;
        double err=0;
        for(int i: new int[]{0,4}) for(int j=0;j<8;j++) for(int p=PAD;p<BAND-PAD;p++) {
            double cross=unit(p,BAND);
            double a=j<4?cross:(j-4)/3.0, b=j<4?j/3.0:cross;
            int side = atlas.getRGB(j%2*WIDTH+(i==0?PAD:WIDTH-1-PAD),N-1-j/2*BAND-p);
            int end = atlas.getRGB(i*END+PAD+(int)round(a*(END-1-2*PAD)),
                N-1-4*BAND-PAD-(int)round(b*(N-4*BAND-1-2*PAD)));
            for(int c=0;c<24;c+=8) {
                err+=abs((side>>c&255)-(end>>c&255));
                samples++;
            }
        }
        System.out.printf("%s %d pairs, mean channel difference %.3f/255%n",wood,samples/3,err/samples);
        if(err/samples>8) throw new AssertionError("Discontinuous grain");
    }
    public static void main(String[] args) throws Exception {
        bake("black_walnut",-24,5,2.68,1.09);
        bake("maple",10,-35,2.24,.68);
        bake("rosewood",-31,17,2.78,.94);
    }
}
