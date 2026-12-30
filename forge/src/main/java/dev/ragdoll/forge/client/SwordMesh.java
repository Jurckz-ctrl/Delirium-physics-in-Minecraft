package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Unit sword, grip at the origin and tip at +X. The edge lies in the local XY plane. */
final class SwordMesh {
    private SwordMesh() {}
    private static final ResourceLocation WHITE=new ResourceLocation("minecraft","textures/misc/white.png");
    private static final int STEEL=0, EDGE=1, SHADE=2, BRASS=3, LEATHER=4;
    private static final int[] IRON={0xb3c7da,0xf3fbff,0x647c96,0xcb9645,0x533125};
    private static final int[] GOLD={0xe3a325,0xfff6a3,0xa66b15,0xfcda65,0x482c26};
    private static final int[] STONE={0x878b95,0xd3d7dc,0x555661,0x686672,0x68482b};
    private static final int[] WOOD={0xa5713b,0xdda86c,0x734421,0x855631,0x573723};
    private static final int[] DIAMOND={0x26bebd,0xb3fff7,0x10767a,0x338e8b,0x3d3036};
    private static final int[] NETHERITE={0x52495d,0xc3adcb,0x30283b,0x806380,0x28202a};

    // Keep modded swords on their own item models.
    static int[] palette(Item item) {
        if (item==Items.IRON_SWORD) return IRON;
        if (item==Items.GOLDEN_SWORD) return GOLD;
        if (item==Items.STONE_SWORD) return STONE;
        if (item==Items.WOODEN_SWORD) return WOOD;
        if (item==Items.DIAMOND_SWORD) return DIAMOND;
        if (item==Items.NETHERITE_SWORD) return NETHERITE;
        return null;
    }

    record Face(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color, Vector3f normal) {
        Face(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color) {
            this(a,b,c,d,color,new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a)).normalize());
        }
    }
    static final List<Face> FACES=build();

    private static List<Face> build() {
        List<Face> faces=new ArrayList<>();
        // A raised spine, two sloping flats per side and narrow polished cutting edges.
        float[] y={0,-.045f,-.064f,-.045f,0,.045f,.064f,.045f};
        float[] z={.035f,.019f,0,-.019f,-.035f,-.019f,0,.019f};
        int[] color={SHADE,EDGE,EDGE,STEEL,SHADE,EDGE,EDGE,STEEL};
        float[] stations={.115f,.79f,1}, widths={1,.78f,0};
        for(int k=0;k<2;k++) for(int i=0;i<8;i++) {
            int j=(i+1)%8;
            float x=stations[k], end=stations[k+1], r=widths[k], s=widths[k+1];
            faces.add(new Face(new Vector3f(x,y[i]*r,z[i]*r),new Vector3f(x,y[j]*r,z[j]*r),
                    new Vector3f(end,y[j]*s,z[j]*s),new Vector3f(end,y[i]*s,z[i]*s),color[i]));
        }
        box(faces,-.19f,.10f,.035f,.035f,LEATHER);
        box(faces,-.22f,-.16f,.053f,.046f,BRASS);
        box(faces,.072f,.128f,.17f,.042f,BRASS);
        box(faces,.055f,.148f,.065f,.052f,SHADE);
        return List.copyOf(faces);
    }

    private static void box(List<Face> faces,float x0,float x1,float y,float z,int color) {
        Vector3f[] p=new Vector3f[8];
        for(int i=0;i<8;i++) p[i]=new Vector3f((i&1)==0?x0:x1,(i&2)==0?-y:y,(i&4)==0?-z:z);
        for(int[] q:new int[][]{{0,4,6,2},{1,3,7,5},{0,1,5,4},{2,6,7,3},{0,2,3,1},{4,5,7,6}})
            faces.add(new Face(p[q[0]],p[q[1]],p[q[2]],p[q[3]],color));
    }

    static void draw(PoseStack.Pose pose,MultiBufferSource buffers,int light,ItemStack stack,int[] colors) {
        var out=ItemRenderer.getFoilBufferDirect(buffers,RenderType.entityCutoutNoCull(WHITE),true,stack.hasFoil());
        for (var f:FACES) {
            int rgb=colors[f.color];
            vertex(pose,out,light,f.a,f.normal,rgb,0,0);
            vertex(pose,out,light,f.b,f.normal,rgb,0,1);
            vertex(pose,out,light,f.c,f.normal,rgb,1,1);
            vertex(pose,out,light,f.d,f.normal,rgb,1,0);
        }
    }

    private static void vertex(PoseStack.Pose pose,VertexConsumer out,int light,Vector3f p,Vector3f n,int rgb,float u,float v) {
        out.vertex(pose.pose(),p.x,p.y,p.z).color(rgb>>16,(rgb>>8)&255,rgb&255,255).uv(u,v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(pose.normal(),n.x,n.y,n.z).endVertex();
    }
}
