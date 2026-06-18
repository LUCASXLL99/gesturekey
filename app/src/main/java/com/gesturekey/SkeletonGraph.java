package com.gesturekey;

public final class SkeletonGraph {
    private static final int[][] BONES = {
            { 0,  1}, { 1,  2}, { 2,  3}, { 3,  4},

            { 0,  5}, { 5,  6}, { 6,  7}, { 7,  8},

            { 0,  9}, { 9, 10}, {10, 11}, {11, 12},

            { 0, 13}, {13, 14}, {14, 15}, {15, 16},

            { 0, 17}, {17, 18}, {18, 19}, {19, 20}
    };

    public static final int N_BONES   = 20;
    public static final int N_JOINTS  = 21;

    public static final int[] CHAIN_THUMB   = {0, 1, 2, 3, 4};
    public static final int[] CHAIN_INDEX   = {0, 5, 6, 7, 8};
    public static final int[] CHAIN_MIDDLE  = {0, 9, 10, 11, 12};
    public static final int[] CHAIN_RING    = {0, 13, 14, 15, 16};
    public static final int[] CHAIN_PINKY   = {0, 17, 18, 19, 20};

    public static final int[][] FINGER_CHAINS = {
            CHAIN_THUMB, CHAIN_INDEX, CHAIN_MIDDLE, CHAIN_RING, CHAIN_PINKY
    };

    private static final int[] BASE_BONE_IDX = {0, 4, 8, 12, 16};

    private static final int[] TOPO_DEPTH = {
            0,
            1,
            2,
            3,
            4,
            1,
            2,
            3,
            4,
            1,
            2,
            3,
            4,
            1,
            2,
            3,
            4,
            1,
            2,
            3,
            4
    };

    private SkeletonGraph() {}

    public static float[][] boneVectors(float[][] lm) {
        float scale = HandFeatureExtractor.palmScaleRobust(lm);
        if (scale < 1e-6f) scale = 1e-6f;
        float[][] out = new float[N_BONES][3];
        for (int b = 0; b < N_BONES; b++) {
            int o = BONES[b][0], d = BONES[b][1];
            out[b][0] = (lm[d][0] - lm[o][0]) / scale;
            out[b][1] = (lm[d][1] - lm[o][1]) / scale;
            out[b][2] = (lm[d][2] - lm[o][2]) / scale;
        }
        return out;
    }

    public static float[][] boneVectorsPalmFrame(float[][] lm) {
        float ax3x = lm[9][0]-lm[0][0], ax3y = lm[9][1]-lm[0][1], ax3z = lm[9][2]-lm[0][2];
        float axNorm = (float)Math.sqrt(ax3x*ax3x + ax3y*ax3y + ax3z*ax3z);
        if (axNorm < 1e-6f) axNorm = 1e-6f;
        ax3x /= axNorm; ax3y /= axNorm; ax3z /= axNorm;

        float v1x = lm[5][0]-lm[0][0],  v1y = lm[5][1]-lm[0][1],  v1z = lm[5][2]-lm[0][2];
        float v2x = lm[17][0]-lm[0][0], v2y = lm[17][1]-lm[0][1], v2z = lm[17][2]-lm[0][2];
        float nrx = v1y*v2z - v1z*v2y;
        float nry = v1z*v2x - v1x*v2z;
        float nrz = v1x*v2y - v1y*v2x;
        float nrNorm = (float)Math.sqrt(nrx*nrx + nry*nry + nrz*nrz);
        if (nrNorm < 1e-6f) nrNorm = 1e-6f;
        nrx /= nrNorm; nry /= nrNorm; nrz /= nrNorm;

        float dotXN = ax3x*nrx + ax3y*nry + ax3z*nrz;
        float az3x = nrx - dotXN*ax3x;
        float az3y = nry - dotXN*ax3y;
        float az3z = nrz - dotXN*ax3z;
        float azNorm = (float)Math.sqrt(az3x*az3x + az3y*az3y + az3z*az3z);
        if (azNorm < 1e-6f) { az3x = 0f; az3y = 0f; az3z = 1f; }
        else { az3x /= azNorm; az3y /= azNorm; az3z /= azNorm; }

        float ay3x = az3y*ax3z - az3z*ax3y;
        float ay3y = az3z*ax3x - az3x*ax3z;
        float ay3z = az3x*ax3y - az3y*ax3x;

        float sc = HandFeatureExtractor.palmScaleRobust(lm);
        if (sc < 1e-6f) sc = 1e-6f;

        float[][] out = new float[N_BONES][3];
        for (int b = 0; b < N_BONES; b++) {
            int orig = BONES[b][0], dest = BONES[b][1];
            float ex = lm[dest][0] - lm[orig][0];
            float ey = lm[dest][1] - lm[orig][1];
            float ez = lm[dest][2] - lm[orig][2];

            out[b][0] = (ex*ax3x + ey*ax3y + ez*ax3z) / sc;
            out[b][1] = (ex*ay3x + ey*ay3y + ez*ay3z) / sc;
            out[b][2] = (ex*az3x + ey*az3y + ez*az3z) / sc;
        }
        return out;
    }

    public static float[] boneFeatureVector(float[][] lm) {
        float[][] bones = boneVectorsPalmFrame(lm);
        float[] out = new float[N_BONES * 3];
        for (int b = 0; b < N_BONES; b++) {
            out[b*3]   = bones[b][0];
            out[b*3+1] = bones[b][1];
            out[b*3+2] = bones[b][2];
        }
        return out;
    }

    public static float[][] fingerChainFeatures(float[][] lm) {
        float sc = HandFeatureExtractor.palmScaleRobust(lm);
        if (sc < 1e-6f) sc = 1e-6f;

        float[][] out = new float[5][4];
        for (int f = 0; f < 5; f++) {
            int[] chain = FINGER_CHAINS[f];
            float chainLen = 0f;
            for (int k = 0; k < 3; k++) {
                float ax = lm[chain[k+1]][0] - lm[chain[k]][0];
                float ay = lm[chain[k+1]][1] - lm[chain[k]][1];
                float az = lm[chain[k+1]][2] - lm[chain[k]][2];
                chainLen += (float)Math.sqrt(ax*ax + ay*ay + az*az);
            }

            for (int k = 1; k <= 3; k++) {
                if (k >= chain.length - 1) break;

                float b1x = lm[chain[k]][0] - lm[chain[k-1]][0];
                float b1y = lm[chain[k]][1] - lm[chain[k-1]][1];
                float b1z = lm[chain[k]][2] - lm[chain[k-1]][2];
                float b2x = lm[chain[k+1]][0] - lm[chain[k]][0];
                float b2y = lm[chain[k+1]][1] - lm[chain[k]][1];
                float b2z = lm[chain[k+1]][2] - lm[chain[k]][2];
                float n1 = (float)Math.sqrt(b1x*b1x+b1y*b1y+b1z*b1z);
                float n2 = (float)Math.sqrt(b2x*b2x+b2y*b2y+b2z*b2z);
                if (n1 < 1e-9f || n2 < 1e-9f) {
                    out[f][k-1] = 180f;
                    continue;
                }
                float cos = (b1x*b2x+b1y*b2y+b1z*b2z)/(n1*n2);
                cos = Math.max(-1f, Math.min(1f, cos));
                out[f][k-1] = (float)Math.toDegrees(Math.acos(cos));
            }
            out[f][3] = chainLen / sc;
        }
        return out;
    }

    public static float[] adjacentFingerSpread(float[][] lm) {
        int[] mcpIdx = {1, 5, 9, 13, 17};
        float[] spread = new float[4];
        for (int i = 0; i < 4; i++) {
            float ax = lm[mcpIdx[i]][0]   - lm[0][0];
            float ay = lm[mcpIdx[i]][1]   - lm[0][1];
            float az = lm[mcpIdx[i]][2]   - lm[0][2];
            float bx = lm[mcpIdx[i+1]][0] - lm[0][0];
            float by = lm[mcpIdx[i+1]][1] - lm[0][1];
            float bz = lm[mcpIdx[i+1]][2] - lm[0][2];
            float na = (float)Math.sqrt(ax*ax+ay*ay+az*az);
            float nb = (float)Math.sqrt(bx*bx+by*by+bz*bz);
            if (na < 1e-9f || nb < 1e-9f) { spread[i]=0f; continue; }
            float cos = (ax*bx+ay*by+az*bz)/(na*nb);
            cos = Math.max(-1f, Math.min(1f, cos));
            spread[i] = (float)Math.toDegrees(Math.acos(cos));
        }
        return spread;
    }

    public static float[] phalangParallelism(float[][] lm) {
        int[][] lvlMcp = {{5,6},{9,10},{13,14},{17,18}};
        int[][] lvlPip = {{6,7},{10,11},{14,15},{18,19}};
        int[][] lvlDip = {{7,8},{11,12},{15,16},{19,20}};
        int[][][] levels = {lvlMcp, lvlPip, lvlDip};

        float[] out = new float[3];
        for (int lvl = 0; lvl < 3; lvl++) {
            int[][] pairs = levels[lvl];

            float sumPar = 0f;
            int count = 0;
            float[][] vecs = new float[4][3];
            for (int i=0;i<4;i++) {
                int o=pairs[i][0], d=pairs[i][1];
                float ex=lm[d][0]-lm[o][0], ey=lm[d][1]-lm[o][1], ez=lm[d][2]-lm[o][2];
                float n=(float)Math.sqrt(ex*ex+ey*ey+ez*ez);
                if (n < 1e-9f) n=1f;
                vecs[i][0]=ex/n; vecs[i][1]=ey/n; vecs[i][2]=ez/n;
            }
            for (int i=0;i<4;i++) for (int j=i+1;j<4;j++) {
                float dot = vecs[i][0]*vecs[j][0]+vecs[i][1]*vecs[j][1]+vecs[i][2]*vecs[j][2];
                sumPar += Math.abs(dot);
                count++;
            }
            out[lvl] = count > 0 ? sumPar/count : 0f;
        }
        return out;
    }

    public static float[] graphFeatureVector(float[][] lm) {
        float[] out = new float[40];
        int pos = 0;

        float[][] chains = fingerChainFeatures(lm);
        for (int f = 0; f < 5; f++) {
            for (int k = 0; k < 4; k++) {
                float v = k < 3 ? chains[f][k] / 180f : chains[f][k];
                out[pos++] = Math.max(0f, Math.min(2f, v));
            }
        }

        float[] spread = adjacentFingerSpread(lm);
        for (float s : spread) out[pos++] = Math.max(0f, Math.min(1f, s / 90f));

        float[] par = phalangParallelism(lm);
        for (float p : par) out[pos++] = p;

        float ox  = lm[0][0], oy = lm[0][1];
        float dx  = lm[9][0] - ox, dy = lm[9][1] - oy;
        float sc  = (float)Math.sqrt(dx*dx + dy*dy);
        if (sc < 1e-6f) sc = 1e-6f;
        float axX = dx/sc, axY = dy/sc, ayX = -axY, ayY = axX;
        int[] mcps = {5, 9, 13, 17};
        for (int m : mcps) {
            float ex = lm[m][0] - ox, ey = lm[m][1] - oy;
            out[pos++] = (ex*axX + ey*axY) / sc;
            out[pos++] = (ex*ayX + ey*ayY) / sc;
        }

        Quaternion q = Quaternion.fromPalmLandmarks(lm);
        out[pos++] = q.w;
        out[pos++] = q.x;
        out[pos++] = q.y;
        out[pos++] = q.z;
        out[pos++] = q.palmFacingScore();

        return out;
    }

    public static int depth(int jointIdx) {
        return (jointIdx >= 0 && jointIdx < N_JOINTS) ? TOPO_DEPTH[jointIdx] : -1;
    }

    public static int[] boneEndpoints(int b) {
        return new int[]{ BONES[b][0], BONES[b][1] };
    }

    public static String boneName(int b) {
        if (b < 0 || b >= N_BONES) return "UNKNOWN";
        String[] names = {
                "THUMB_CMC","THUMB_MCP","THUMB_IP","THUMB_TIP",
                "INDEX_MCP","INDEX_PIP","INDEX_DIP","INDEX_TIP",
                "MIDDLE_MCP","MIDDLE_PIP","MIDDLE_DIP","MIDDLE_TIP",
                "RING_MCP","RING_PIP","RING_DIP","RING_TIP",
                "PINKY_MCP","PINKY_PIP","PINKY_DIP","PINKY_TIP"
        };
        return names[b];
    }
}
