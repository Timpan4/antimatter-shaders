package ee.vance.amshaders.pack;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ShadowVolumeTest {
    private static Matrix4f view(double yaw, double pitch) {
        return new Matrix4f().rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw));
    }

    private static boolean holds(Matrix4f p, double yaw, double pitch, double startPitch) {
        return ShadowVolume.containsFrustum(p, view(yaw, startPitch + pitch), ShadowVolume.padded(p, new Matrix4f()), view(0, startPitch));
    }

    @Test
    void turnsThatStayInsideTheWiderView() {
        for (float fov : new float[]{50, 70, 90}) {
            Matrix4f p = new Matrix4f().perspective((float) Math.toRadians(fov), 16 / 9f, 0.05f, 512);
            Matrix4f wide = ShadowVolume.padded(p, new Matrix4f());
            assertTrue(Math.abs(Math.toDegrees(Math.atan(1 / wide.m00()) - Math.atan(1 / p.m00())) - 10) < 1e-3, "10 degrees sideways");
            assertTrue(Math.abs(Math.toDegrees(Math.atan(1 / wide.m11()) - Math.atan(1 / p.m11())) - 10) < 1e-3, "10 degrees up");
            assertTrue(wide.m22() == p.m22() && wide.m23() == p.m23() && wide.m32() == p.m32(), "depth untouched");
            assertTrue(holds(p, 0, 0, 0) && holds(p, 0, 0, 40), "still");
            assertTrue(holds(p, 8, 0, 0) && holds(p, -8, 0, 0), "8 degree pan at fov " + fov);
            assertTrue(holds(p, 0, 5, 0) && holds(p, 0, -5, 0), "5 degree tilt at fov " + fov);
            for (double out : new double[]{18, 30, 90, 180, 200}) {
                assertTrue(!holds(p, out, 0, 0) && !holds(p, -out, 0, 0), out + " degree pan");
                if (out <= 90) assertTrue(!holds(p, 0, out, 0) && !holds(p, 0, -out, 0), out + " degree tilt");
            }
            Matrix4f zoomed = new Matrix4f().perspective((float) Math.toRadians(fov / 2), 16 / 9f, 0.05f, 512);
            assertTrue(ShadowVolume.containsFrustum(zoomed, view(0, 0), wide, view(0, 0)), "zooming in");
            assertTrue(!ShadowVolume.containsFrustum(new Matrix4f().perspective((float) Math.toRadians(fov + 25), 16 / 9f, 0.05f, 512), view(0, 0), wide, view(0, 0)), "zooming out");
        }
        Matrix4f broad = new Matrix4f().perspective((float) Math.toRadians(170), 2, 0.05f, 512);
        assertTrue(ShadowVolume.padded(broad, new Matrix4f()).m00() <= broad.m00(), "never narrower");
        Matrix4f bad = new Matrix4f().m00(Float.NaN);
        assertTrue(!ShadowVolume.containsFrustum(bad, view(0, 0), bad, view(0, 0)), "invalid view");

        // Whenever a pan is accepted, no sampled point of the new view may be outside the padded one.
        Random random = new Random(12);
        int inside = 0, outside = 0;
        for (int i = 0; i < 20_000; i++) {
            Matrix4f p = new Matrix4f().perspective((float) Math.toRadians(30 + random.nextInt(80)), 1 + random.nextFloat(), 0.05f, 512)
                    .rotateZ((random.nextFloat() - 0.5f) * 0.06f).translate(random.nextFloat() * 0.1f, random.nextFloat() * 0.1f, 0);
            Matrix4f wide = ShadowVolume.padded(p, new Matrix4f());
            double yaw = random.nextDouble() * 360, pitch = random.nextDouble() * 160 - 80;
            Matrix4f then = view(yaw, pitch);
            Matrix4f now = view(yaw + random.nextGaussian() * 9, pitch + random.nextGaussian() * 9);
            boolean ok = ShadowVolume.containsFrustum(p, now, wide, then);
            Matrix4f back = p.mul(now, new Matrix4f()).invert(), clip = wide.mul(then, new Matrix4f());
            Vector3f from = back.transformProject(new Vector3f(0, 0, -1));
            boolean lost = false;
            for (int k = 0; k < 24; k++) {
                float x = k < 4 ? (k & 1) * 2 - 1 : random.nextFloat() * 2 - 1, y = k < 4 ? (k & 2) - 1 : random.nextFloat() * 2 - 1;
                Vector3f ray = back.transformProject(new Vector3f(x, y, 0)).sub(back.transformProject(new Vector3f(x, y, -1))).normalize();
                Vector4f q = clip.transform(new Vector4f(ray, 0));
                lost |= Math.abs(q.x) > q.w * 1.0002f || Math.abs(q.y) > q.w * 1.0002f;
            }
            assertTrue(!ok || !lost, "accepted a view with an uncovered ray at " + i);
            if (ok) inside++; else outside++;
        }
        assertTrue(inside > 2000 && outside > 2000, "both answers seen");
    }

    @Test
    void nothingWhoseShadowReachesThePictureIsLeftOut() {
        ShadowVolume volume=new ShadowVolume();
        Matrix4f projection=new Matrix4f().perspective((float)Math.toRadians(90),1,0.1f,128);
        Matrix4f identity=new Matrix4f();
        assertTrue(!volume.misses(100,100,100,101,101,101),"no view");
        volume.set(projection,identity,new Matrix4f().rotateX((float)-Math.PI/2),0,0,0);
        assertTrue(!volume.misses(0,0,-30,1,1,-29),"visible");
        assertTrue(!volume.misses(0,60,-30,1,61,-29),"offscreen shadow reaches floor");
        assertTrue(volume.misses(0,-60,-30,1,-59,-29),"shadow continues away from view");
        assertTrue(volume.misses(60,0,-30,61,1,-29),"side outside sweep");
        assertTrue(!volume.misses(1,1,5,2,2,6),"nearby");
        assertTrue(!volume.misses(1,1,5,Double.POSITIVE_INFINITY,2,6),"infinite box");
        assertTrue(!volume.misses(Double.NaN,1,5,5,2,6),"invalid box");
        volume.reset();
        assertTrue(!volume.misses(60,0,-30,61,1,-29),"cached pass");
        Random rng=new Random(98765);
        int hit=0,rejected=0;
        for(int i=0;i<20000;i++){
            Matrix4f view=new Matrix4f().rotateYXZ(rng.nextFloat()*6,rng.nextFloat()*3-1.5f,0);
            Matrix4f light=new Matrix4f().rotateYXZ(rng.nextFloat()*6,rng.nextFloat()*3-1.5f,0);
            Vector3f ray=light.transformDirection(new Vector3f(0,0,-1));
            Vector3f point=new Vector3f(rng.nextFloat()*200-100,rng.nextFloat()*200-100,rng.nextFloat()*200-100);
            double x=15000000.0+point.x, y=100+point.y,z=-19000000.0+point.z;
            volume.set(projection,view,light,15000000.0,100,-19000000.0);
            boolean skip=volume.misses(x-1,y-1,z-1,x+1,y+1,z+1);
            if(skip)rejected++;
            Matrix4f clip=projection.mul(view,new Matrix4f());
            for(int t=0;t<=256;t+=4){
                Vector4f p=clip.transform(new Vector4f(point.x+t*ray.x,point.y+t*ray.y,point.z+t*ray.z,1));
                if(Math.abs(p.x)<p.w && Math.abs(p.y)<p.w && Math.abs(p.z)<p.w){
                    assertTrue(!skip,"false negative at sample "+i);hit++;break;
                }
            }
        }
        assertTrue(hit>1000 && rejected>1000,"exercise both branches");
    }

    @Test
    void theSweepAroundKeepsWhatASmallTurnBringsIn() {
        Matrix4f p = new Matrix4f().perspective((float) Math.toRadians(70), 1, 0.05f, 512), down = new Matrix4f().rotateX((float) -Math.PI / 2);
        ShadowSweep s = new ShadowSweep();
        double x = 40 * Math.tan(Math.toRadians(42));
        s.look(p, new Matrix4f(), down);
        assertFalse(s.seen(x, 0, -40, x + 1, 1, -39));
        s.lookAround(p, new Matrix4f(), down);
        assertTrue(s.seen(x, 0, -40, x + 1, 1, -39));
        assertFalse(s.seen(3 * x, 0, -40, 3 * x + 1, 1, -39));
    }
}
