package com.framebound.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;

/** The old geometry builders transform each vertex into render space up front.
 * Each submission owns a separate immutable-after-extraction vertex stream. */
public record SceneBuffers(SubmitNodeCollector collector) {
    public VertexConsumer getBuffer(RenderType type) {
        Stream stream = new Stream();
        collector.submitCustomGeometry(new PoseStack(), type, (pose, sink) -> stream.emit(sink));
        return stream;
    }

    private static final class Stream implements VertexConsumer {
        private static final int STRIDE = 13;
        private float[] data = new float[STRIDE * 16];
        private int offset = -STRIDE;

        public VertexConsumer addVertex(float x,float y,float z) {
            offset += STRIDE;
            if(offset == data.length) data = java.util.Arrays.copyOf(data,data.length*2);
            data[offset]=x; data[offset+1]=y; data[offset+2]=z;
            data[offset+3]=Float.intBitsToFloat(-1);
            return this;
        }
        public VertexConsumer setColor(int r,int g,int b,int a) { return setColor(a<<24|r<<16|g<<8|b); }
        public VertexConsumer setColor(int color) { data[offset+3]=Float.intBitsToFloat(color); return this; }
        public VertexConsumer setUv(float u,float v) {data[offset+4]=u; data[offset+5]=v;return this;}
        public VertexConsumer setUv1(int u,int v) {data[offset+6]=Float.intBitsToFloat(u|(v<<16));return this;}
        public VertexConsumer setUv2(int u,int v) {data[offset+7]=Float.intBitsToFloat(u|(v<<16));return this;}
        public VertexConsumer setUv3(float u,float v) {data[offset+11]=u;data[offset+12]=v;return this;}
        public VertexConsumer setNormal(float x,float y,float z){data[offset+8]=x;data[offset+9]=y;data[offset+10]=z;return this;}
        public VertexConsumer setLineWidth(float w){data[offset+11]=w;return this;}
        void emit(VertexConsumer out) {
            for(int i=0;i<=offset;i+=STRIDE) {
                out.addVertex(data[i],data[i+1],data[i+2]).setColor(Float.floatToRawIntBits(data[i+3]));
                if(data[i+11]==0) out.setUv(data[i+4],data[i+5]).setOverlay(Float.floatToRawIntBits(data[i+6])).setLight(Float.floatToRawIntBits(data[i+7]));
                out.setNormal(data[i+8],data[i+9],data[i+10]);
                if(data[i+11]!=0) out.setLineWidth(data[i+11]);
            }
        }
    }
}
