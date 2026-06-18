package com.gesturekey;

public final class HandFeatureExtractor {
    private static final int WRIST      = 0;
    private static final int THUMB_CMC  = 1;
    private static final int THUMB_MCP  = 2;
    private static final int THUMB_IP   = 3;
    private static final int THUMB_TIP  = 4;
    private static final int INDEX_MCP  = 5;
    private static final int INDEX_PIP  = 6;
    private static final int INDEX_DIP  = 7;
    private static final int INDEX_TIP  = 8;
    private static final int MIDDLE_MCP = 9;
    private static final int MIDDLE_PIP = 10;
    private static final int MIDDLE_DIP = 11;
    private static final int MIDDLE_TIP = 12;
    private static final int RING_MCP   = 13;
    private static final int RING_PIP   = 14;
    private static final int RING_DIP   = 15;
    private static final int RING_TIP   = 16;
    private static final int PINKY_MCP  = 17;
    private static final int PINKY_PIP  = 18;
    private static final int PINKY_DIP  = 19;
    private static final int PINKY_TIP  = 20;

    public static final float ANGLE_EXTENDED = 150f;
    public static final float ANGLE_HALF     = 100f;
    public static final float ANGLE_CURL     =  70f;

    public static final float INDEX_PIP_HOOK_MAX    = 120f;
    public static final float INDEX_PIP_HOOK_MIN    =  60f;
    public static final float INDEX_DIP_HOOK_MIN    = 115f;
    public static final float INDEX_HOOK_SCORE_BAND =  30f;

    private static final float Z_SCALE_FLOOR = 0.005f;

    public static float palmScaleRobust(float[][] lm) {
        float s = dist3d(lm, WRIST, INDEX_MCP)
                + dist3d(lm, WRIST, MIDDLE_MCP)
                + dist3d(lm, WRIST, RING_MCP)
                + dist3d(lm, WRIST, PINKY_MCP)
                + dist3d(lm, WRIST, THUMB_CMC);
        float mean = s / 5f;
        return mean < 1e-6f ? 1f : mean;
    }

    public static float palmScaleZ(float[][] lm) {
        float wZ = lm[WRIST][2];
        float sum = Math.abs(lm[INDEX_MCP][2]  - wZ)
                + Math.abs(lm[MIDDLE_MCP][2] - wZ)
                + Math.abs(lm[RING_MCP][2]   - wZ)
                + Math.abs(lm[PINKY_MCP][2]  - wZ)
                + Math.abs(lm[THUMB_CMC][2]  - wZ);
        float mean = sum / 5f;
        return mean < Z_SCALE_FLOOR ? Z_SCALE_FLOOR : mean;
    }

    public static float normalizeZ(float rawZ, float zScale) {
        return rawZ / zScale;
    }

    public static float thumbZOffsetNorm(float[][] lm) {
        float raw   = lm[THUMB_TIP][2] - lm[THUMB_MCP][2];
        float scale = palmScaleZ(lm);
        return raw / scale;
    }

    public static float thumbZOffset(float[][] lm) {
        return lm[THUMB_TIP][2] - lm[THUMB_MCP][2];
    }

    public static float fingerZSpreadNorm(float[][] lm) {
        float scale = palmScaleZ(lm);
        return fingerZSpread(lm) / scale;
    }

    public static float fingerZSpread(float[][] lm) {
        float minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        int[] tips = {THUMB_TIP, INDEX_TIP, MIDDLE_TIP, RING_TIP, PINKY_TIP};
        for (int t : tips) {
            if (lm[t][2] < minZ) minZ = lm[t][2];
            if (lm[t][2] > maxZ) maxZ = lm[t][2];
        }
        return maxZ - minZ;
    }

    public static float relativeZNorm(float[][] lm, int a, int b) {
        return (lm[a][2] - lm[b][2]) / palmScaleZ(lm);
    }

    public static float relativeZ(float[][] lm, int a, int b) {
        return lm[a][2] - lm[b][2];
    }

    public static boolean isIndexHooked(float[][] lm) {
        float pip = jointAngle(lm, INDEX_MCP, INDEX_PIP, INDEX_DIP, true);
        float dip = jointAngle(lm, INDEX_PIP, INDEX_DIP, INDEX_TIP, true);
        return pip < INDEX_PIP_HOOK_MAX && pip > INDEX_PIP_HOOK_MIN && dip > INDEX_DIP_HOOK_MIN;
    }

    public static float indexHookScore(float[][] lm) {
        float pip      = jointAngle(lm, INDEX_MCP, INDEX_PIP, INDEX_DIP, true);
        float dip      = jointAngle(lm, INDEX_PIP, INDEX_DIP, INDEX_TIP, true);
        float center   = (INDEX_PIP_HOOK_MAX + INDEX_PIP_HOOK_MIN) * 0.5f;
        float pipScore = Math.max(0f, 1f - Math.abs(pip - center) / INDEX_HOOK_SCORE_BAND);
        float dipScore = Math.max(0f, Math.min(1f, (dip - INDEX_DIP_HOOK_MIN) / 35f));
        return pipScore * 0.65f + dipScore * 0.35f;
    }

    public static float thumbZRelativeToIndexMiddle(float[][] lm) {
        float refZ       = (lm[INDEX_TIP][2] + lm[MIDDLE_TIP][2]) * 0.5f;
        float normFactor = Math.max(0.01f, fingerZSpread(lm));
        return (lm[THUMB_TIP][2] - refZ) / normFactor;
    }

    public static float jointAngle(float[][] lm, int a, int b, int c, boolean useZ) {
        float bax = lm[a][0]-lm[b][0], bay = lm[a][1]-lm[b][1], baz = useZ ? lm[a][2]-lm[b][2] : 0f;
        float bcx = lm[c][0]-lm[b][0], bcy = lm[c][1]-lm[b][1], bcz = useZ ? lm[c][2]-lm[b][2] : 0f;
        float dot = bax*bcx + bay*bcy + baz*bcz;
        float mA  = (float)Math.sqrt(bax*bax + bay*bay + baz*baz);
        float mC  = (float)Math.sqrt(bcx*bcx + bcy*bcy + bcz*bcz);
        if (mA < 1e-6f || mC < 1e-6f) return 180f;
        float cos = Math.max(-1f, Math.min(1f, dot / (mA * mC)));
        return (float)Math.toDegrees(Math.acos(cos));
    }

    public static float fingerExtensionAngle(float[][] lm, int mcp, int pip, int dip, int tip, boolean useZ) {
        return (jointAngle(lm, WRIST, mcp, pip, useZ)
                + jointAngle(lm, mcp, pip, dip, useZ)
                + jointAngle(lm, pip, dip, tip, useZ)) / 3f;
    }

    public static float indexExtensionAngle(float[][] lm) {
        return fingerExtensionAngle(lm, INDEX_MCP, INDEX_PIP, INDEX_DIP, INDEX_TIP, true);
    }

    public static float thumbExtensionAngle(float[][] lm) {
        return (jointAngle(lm, THUMB_CMC, THUMB_MCP, THUMB_IP, true)
                + jointAngle(lm, THUMB_MCP, THUMB_IP, THUMB_TIP, true)) / 2f;
    }

    public static float fingerExtensionRatio(float[][] lm, int mcp, int pip, int dip, int tip) {
        float angle = fingerExtensionAngle(lm, mcp, pip, dip, tip, true);
        return Math.max(0f, Math.min(1f, (angle - ANGLE_CURL) / (ANGLE_EXTENDED - ANGLE_CURL)));
    }

    public static float[] tipDistanceMatrix(float[][] lm) {
        float scale = palmScaleRobust(lm);
        int[] tips  = {THUMB_TIP, INDEX_TIP, MIDDLE_TIP, RING_TIP, PINKY_TIP};
        float[] mat = new float[10];
        int k = 0;
        for (int i = 0; i < 5; i++)
            for (int j = i+1; j < 5; j++)
                mat[k++] = dist3d(lm, tips[i], tips[j]) / scale;
        return mat;
    }

    public static float[] thumbSpreadDistances(float[][] lm) {
        float scale = palmScaleRobust(lm);
        return new float[]{
                dist3d(lm, THUMB_TIP, INDEX_TIP)  / scale,
                dist3d(lm, THUMB_TIP, MIDDLE_TIP) / scale,
                dist3d(lm, THUMB_TIP, RING_TIP)   / scale,
                dist3d(lm, THUMB_TIP, PINKY_TIP)  / scale,
        };
    }

    public static float[] palmNormal(float[][] lm) {
        float ax = lm[INDEX_MCP][0]-lm[WRIST][0], ay = lm[INDEX_MCP][1]-lm[WRIST][1], az = lm[INDEX_MCP][2]-lm[WRIST][2];
        float bx = lm[PINKY_MCP][0]-lm[WRIST][0], by = lm[PINKY_MCP][1]-lm[WRIST][1], bz = lm[PINKY_MCP][2]-lm[WRIST][2];
        float nx = ay*bz-az*by, ny = az*bx-ax*bz, nz = ax*by-ay*bx;
        float mag = (float)Math.sqrt(nx*nx+ny*ny+nz*nz);
        if (mag < 1e-6f) return new float[]{0f,0f,1f};
        return new float[]{nx/mag, ny/mag, nz/mag};
    }

    public static float palmFacingCamera(float[][] lm) {
        return Math.abs(palmNormal(lm)[2]);
    }

    public static boolean isPalmFacingCamera(float[][] lm) {
        return palmFacingCamera(lm) > 0.40f;
    }

    public static boolean isPalmBackFacing(float[][] lm) {
        return palmNormal(lm)[2] < 0f;
    }

    public static final class LandmarkStabilityTracker {
        private static final int WINDOW = 12;
        private final float[][] histX;
        private final float[][] histY;
        private final int landmark;
        private int head = 0, count = 0;

        public LandmarkStabilityTracker(int landmark) {
            this.landmark = landmark;
            this.histX = new float[WINDOW][1];
            this.histY = new float[WINDOW][1];
        }

        public void update(float[][] lm) {
            histX[head % WINDOW][0] = lm[landmark][0];
            histY[head % WINDOW][0] = lm[landmark][1];
            head++;
            if (count < WINDOW) count++;
        }

        public float variance() {
            if (count < 3) return 0f;
            int n = Math.min(count, WINDOW);
            float sumX = 0f, sumY = 0f;
            for (int i = 0; i < n; i++) { sumX += histX[i][0]; sumY += histY[i][0]; }
            float mX = sumX/n, mY = sumY/n;
            float vX = 0f, vY = 0f;
            for (int i = 0; i < n; i++) {
                float dx = histX[i][0]-mX, dy = histY[i][0]-mY;
                vX += dx*dx; vY += dy*dy;
            }
            return (vX+vY)/(2f*n);
        }

        public boolean isStable() { return count >= 4 && variance() < 0.0004f; }
        public void reset()       { head = 0; count = 0; }
    }

    public static float thumbCMCAngle(float[][] lm) {
        return jointAngle(lm, WRIST, THUMB_CMC, THUMB_MCP, true);
    }

    public static float[] fingerCurlProfile(float[][] lm) {
        float range = ANGLE_EXTENDED - ANGLE_CURL;
        float[] out = new float[15];
        out[0]  = clamp01((jointAngle(lm, WRIST,      INDEX_MCP,  INDEX_PIP,  true)-ANGLE_CURL)/range);
        out[1]  = clamp01((jointAngle(lm, INDEX_MCP,  INDEX_PIP,  INDEX_DIP,  true)-ANGLE_CURL)/range);
        out[2]  = clamp01((jointAngle(lm, INDEX_PIP,  INDEX_DIP,  INDEX_TIP,  true)-ANGLE_CURL)/range);
        out[3]  = clamp01((jointAngle(lm, WRIST,      MIDDLE_MCP, MIDDLE_PIP, true)-ANGLE_CURL)/range);
        out[4]  = clamp01((jointAngle(lm, MIDDLE_MCP, MIDDLE_PIP, MIDDLE_DIP, true)-ANGLE_CURL)/range);
        out[5]  = clamp01((jointAngle(lm, MIDDLE_PIP, MIDDLE_DIP, MIDDLE_TIP, true)-ANGLE_CURL)/range);
        out[6]  = clamp01((jointAngle(lm, WRIST,      RING_MCP,   RING_PIP,   true)-ANGLE_CURL)/range);
        out[7]  = clamp01((jointAngle(lm, RING_MCP,   RING_PIP,   RING_DIP,   true)-ANGLE_CURL)/range);
        out[8]  = clamp01((jointAngle(lm, RING_PIP,   RING_DIP,   RING_TIP,   true)-ANGLE_CURL)/range);
        out[9]  = clamp01((jointAngle(lm, WRIST,      PINKY_MCP,  PINKY_PIP,  true)-ANGLE_CURL)/range);
        out[10] = clamp01((jointAngle(lm, PINKY_MCP,  PINKY_PIP,  PINKY_DIP,  true)-ANGLE_CURL)/range);
        out[11] = clamp01((jointAngle(lm, PINKY_PIP,  PINKY_DIP,  PINKY_TIP,  true)-ANGLE_CURL)/range);
        out[12] = (out[3]+out[4]+out[5])/3f;
        out[13] = (out[0]+out[1]+out[2])/3f;
        out[14] = (out[9]+out[10]+out[11])/3f;
        return out;
    }

    public static float indexMiddleAxisAngle(float[][] lm) {
        float ix = lm[INDEX_TIP][0]-lm[INDEX_MCP][0],  iy = lm[INDEX_TIP][1]-lm[INDEX_MCP][1],  iz = lm[INDEX_TIP][2]-lm[INDEX_MCP][2];
        float mx = lm[MIDDLE_TIP][0]-lm[MIDDLE_MCP][0],my = lm[MIDDLE_TIP][1]-lm[MIDDLE_MCP][1],mz = lm[MIDDLE_TIP][2]-lm[MIDDLE_MCP][2];
        float im = (float)Math.sqrt(ix*ix+iy*iy+iz*iz), mm = (float)Math.sqrt(mx*mx+my*my+mz*mz);
        if (im < 1e-6f || mm < 1e-6f) return 0f;
        float dot = (ix*mx+iy*my+iz*mz)/(im*mm);
        return (float)Math.toDegrees(Math.acos(Math.max(-1f,Math.min(1f,dot))));
    }

    public static float indexMiddleMCPSpread(float[][] lm) {
        float scale = palmScaleRobust(lm);
        return dist3d(lm, INDEX_MCP, MIDDLE_MCP) / scale;
    }

    public static int disambiguatePointVsHook(float[][] lm, boolean forceHookPath) {
        float pip = jointAngle(lm, INDEX_MCP, INDEX_PIP, INDEX_DIP, true);
        float dip = jointAngle(lm, INDEX_PIP, INDEX_DIP, INDEX_TIP, true);

        if (pip > 135f) return 4;

        if (pip < INDEX_PIP_HOOK_MAX && pip > INDEX_PIP_HOOK_MIN && dip > INDEX_DIP_HOOK_MIN) {
            float straight = indexStraightness(lm);
            if (straight > 0.80f) return 4;
            return 25;
        }

        float straight = indexStraightness(lm);
        if (straight > 0.75f) return 4;
        if (forceHookPath)    return 25;
        return straight > 0.55f ? 4 : 25;
    }

    public static int disambiguateIndexGesture(float[][] lm, boolean forceGunPath) {
        return disambiguatePointVsHook(lm, forceGunPath);
    }

    public static int disambiguatePointVsHook(float[][] lm) {
        return disambiguatePointVsHook(lm, false);
    }

    public static int disambiguatePointVsGun(float[][] lm) {
        return disambiguatePointVsHook(lm, false);
    }

    public static int disambiguatePeaceVsBunny(float[][] lm) {
        return disambiguatePeaceVsBunnyV2(lm);
    }

    public static int disambiguatePeaceVsBunnyV2(float[][] lm) {
        float scale = palmScaleRobust(lm);
        if (scale < 1e-6f) return 5;

        float tipSpread  = dist3d(lm, 8, 12) / scale;
        float axisAngle  = indexMiddleAxisAngle(lm);
        float axisScore  = Math.max(0f, Math.min(1f, 1f - axisAngle / 25f));
        float parallelism= fingerParallelism(lm);
        float thumbZRel  = thumbZRelativeToIndexMiddle(lm);
        float thumbBehindScore = Math.max(0f, Math.min(1f, 0.5f + thumbZRel));
        float thumbFlex  = thumbFlexRatio(lm);
        float thumbTucked= Math.max(0f, 1f - thumbFlex * 1.8f);
        float mcpSpread  = indexMiddleMCPSpread(lm);
        float mcpScore   = Math.max(0f, Math.min(1f, 1f - mcpSpread / 0.30f));
        float par3D      = indexMiddleParallelism3D(lm);
        float par3DScore = Math.max(0f, Math.min(1f, (par3D - 0.70f) / 0.28f));
        float thumbHeight= thumbTipPalmProximity(lm);
        float thumbHideScore = Math.max(0f, Math.min(1f, 0.5f - thumbHeight));

        float paralScore = Math.max(0f, (parallelism + 1f) / 2f);
        float closeScore = Math.max(0f, Math.min(1f, 1f - tipSpread / 0.45f));

        float bunnyScore = 0.15f * paralScore
                + 0.15f * closeScore
                + 0.15f * axisScore
                + 0.10f * thumbBehindScore
                + 0.10f * thumbTucked
                + 0.08f * mcpScore
                + 0.15f * par3DScore
                + 0.12f * thumbHideScore;

        if (bunnyScore > 0.55f) return 26;
        if (bunnyScore < 0.37f) return 5;

        if (par3D > 0.94f && tipSpread < 0.38f) return 26;
        if (axisAngle > 20f || tipSpread > 0.44f) return 5;
        return (thumbZRel > 0.08f || thumbHeight < -0.05f) && thumbFlex < 0.55f ? 26 : 5;
    }

    public static int disambiguateClawVsHalfOpen(float[][] lm) {
        final float DIP_CLAW_THRESH = 130f;
        final float PIP_CLAW_THRESH = 115f;

        int[][] fingers = {
            {INDEX_PIP,  INDEX_DIP,  INDEX_TIP,  INDEX_MCP,  INDEX_PIP,  INDEX_DIP},
            {MIDDLE_PIP, MIDDLE_DIP, MIDDLE_TIP, MIDDLE_MCP, MIDDLE_PIP, MIDDLE_DIP},
            {RING_PIP,   RING_DIP,   RING_TIP,   RING_MCP,   RING_PIP,   RING_DIP},
            {PINKY_PIP,  PINKY_DIP,  PINKY_TIP,  PINKY_MCP,  PINKY_PIP,  PINKY_DIP},
        };

        float dipSum = 0f, pipSum = 0f;
        for (int[] f : fingers) {
            dipSum += jointAngle(lm, f[0], f[1], f[2], true);
            pipSum += jointAngle(lm, f[3], f[4], f[5], true);
        }
        float dipAvg = dipSum / 4f;
        float pipAvg = pipSum / 4f;

        boolean dipClaw = dipAvg < DIP_CLAW_THRESH;
        boolean pipClaw = pipAvg < PIP_CLAW_THRESH;

        return (dipClaw || pipClaw) ? 23 : 32;
    }

    public static float thumbAbductionAngle(float[][] lm) {
        float px = lm[MIDDLE_MCP][0]-lm[WRIST][0], py = lm[MIDDLE_MCP][1]-lm[WRIST][1], pz = lm[MIDDLE_MCP][2]-lm[WRIST][2];
        float pm = (float)Math.sqrt(px*px+py*py+pz*pz);
        if (pm < 1e-6f) return 0f;
        px/=pm; py/=pm; pz/=pm;
        float tx = lm[THUMB_TIP][0]-lm[THUMB_MCP][0], ty = lm[THUMB_TIP][1]-lm[THUMB_MCP][1], tz = lm[THUMB_TIP][2]-lm[THUMB_MCP][2];
        float tm = (float)Math.sqrt(tx*tx+ty*ty+tz*tz);
        if (tm < 1e-6f) return 0f;
        tx/=tm; ty/=tm; tz/=tm;
        float cos = Math.max(-1f, Math.min(1f, px*tx+py*ty+pz*tz));
        return (float)Math.toDegrees(Math.acos(cos));
    }

    public static float thumbTipToIndexBaseDist(float[][] lm) {
        float scale = palmScaleRobust(lm);
        return dist3d(lm, THUMB_TIP, INDEX_MCP) / scale;
    }

    public static float thumbIndexOpenAngle(float[][] lm) {
        float atx = lm[THUMB_TIP][0]-lm[WRIST][0], aty = lm[THUMB_TIP][1]-lm[WRIST][1], atz = lm[THUMB_TIP][2]-lm[WRIST][2];
        float atm = (float)Math.sqrt(atx*atx+aty*aty+atz*atz);
        if (atm < 1e-6f) return 0f;
        float aix = lm[INDEX_TIP][0]-lm[WRIST][0], aiy = lm[INDEX_TIP][1]-lm[WRIST][1], aiz = lm[INDEX_TIP][2]-lm[WRIST][2];
        float aim = (float)Math.sqrt(aix*aix+aiy*aiy+aiz*aiz);
        if (aim < 1e-6f) return 0f;
        float dot = (atx*aix+aty*aiy+atz*aiz)/(atm*aim);
        return (float)Math.toDegrees(Math.acos(Math.max(-1f,Math.min(1f,dot))));
    }

    public static float fingerParallelism(float[][] lm) {
        float ix = lm[8][0]-lm[5][0], iy = lm[8][1]-lm[5][1], iz = lm[8][2]-lm[5][2];
        float mx = lm[12][0]-lm[9][0],my = lm[12][1]-lm[9][1],mz = lm[12][2]-lm[9][2];
        float im = (float)Math.sqrt(ix*ix+iy*iy+iz*iz), mm = (float)Math.sqrt(mx*mx+my*my+mz*mz);
        if (im < 1e-6f || mm < 1e-6f) return 1f;
        float dot = (ix*mx+iy*my+iz*mz)/(im*mm);
        return Math.max(-1f, Math.min(1f, dot));
    }

    public static float thumbFlexRatio(float[][] lm) {
        return Math.max(0f, Math.min(1f, (thumbExtensionAngle(lm) - 40f) / 130f));
    }

    public static float thumbTipPalmProximity(float[][] lm) {
        float v1x = lm[5][0]-lm[0][0], v1y = lm[5][1]-lm[0][1], v1z = lm[5][2]-lm[0][2];
        float v2x = lm[17][0]-lm[0][0],v2y = lm[17][1]-lm[0][1],v2z = lm[17][2]-lm[0][2];
        float nx = v1y*v2z-v1z*v2y, ny = v1z*v2x-v1x*v2z, nz = v1x*v2y-v1y*v2x;
        float nMag = (float)Math.sqrt(nx*nx+ny*ny+nz*nz);
        if (nMag < 1e-6f) return 0f;
        nx/=nMag; ny/=nMag; nz/=nMag;
        float dx = lm[4][0]-lm[0][0], dy = lm[4][1]-lm[0][1], dz = lm[4][2]-lm[0][2];
        float dist = dx*nx + dy*ny + dz*nz;
        float scale = palmScaleRobust(lm);
        return dist / scale;
    }

    public static float thumbCurvatureScore(float[][] lm) {
        float a1 = angleAtJoint(lm, 1, 2, 3);
        float a2 = angleAtJoint(lm, 2, 3, 4);
        float b1 = Math.max(0f, 1f - a1 / 160f);
        float b2 = Math.max(0f, 1f - a2 / 160f);
        return Math.min(1f, b1 * 0.4f + b2 * 0.6f);
    }

    private static float angleAtJoint(float[][] lm, int a, int b, int c) {
        float bax = lm[a][0]-lm[b][0], bay = lm[a][1]-lm[b][1], baz = lm[a][2]-lm[b][2];
        float bcx = lm[c][0]-lm[b][0], bcy = lm[c][1]-lm[b][1], bcz = lm[c][2]-lm[b][2];
        float mA = (float)Math.sqrt(bax*bax+bay*bay+baz*baz);
        float mC = (float)Math.sqrt(bcx*bcx+bcy*bcy+bcz*bcz);
        if (mA < 1e-6f || mC < 1e-6f) return 180f;
        float dot = (bax*bcx+bay*bcy+baz*bcz)/(mA*mC);
        return (float)Math.toDegrees(Math.acos(Math.max(-1f,Math.min(1f,dot))));
    }

    public static float indexMiddleParallelism3D(float[][] lm) {
        float ix = lm[8][0]-lm[5][0], iy = lm[8][1]-lm[5][1], iz = lm[8][2]-lm[5][2];
        float mx = lm[12][0]-lm[9][0],my = lm[12][1]-lm[9][1],mz = lm[12][2]-lm[9][2];
        float im = (float)Math.sqrt(ix*ix+iy*iy+iz*iz), mm = (float)Math.sqrt(mx*mx+my*my+mz*mz);
        if (im < 1e-6f || mm < 1e-6f) return 0f;
        float dot = (ix*mx+iy*my+iz*mz)/(im*mm);
        return Math.max(-1f,Math.min(1f,dot));
    }

    public static float thumbTipHeightOverPalm(float[][] lm) {
        return thumbTipPalmProximity(lm);
    }

    public static float indexStraightness(float[][] lm) {
        float lx = lm[INDEX_TIP][0]-lm[INDEX_MCP][0], ly = lm[INDEX_TIP][1]-lm[INDEX_MCP][1], lz = lm[INDEX_TIP][2]-lm[INDEX_MCP][2];
        float len = (float)Math.sqrt(lx*lx+ly*ly+lz*lz);
        if (len < 1e-6f) return 1f;
        lx/=len; ly/=len; lz/=len;
        float totalDev = 0f;
        for (int pt : new int[]{INDEX_PIP, INDEX_DIP}) {
            float ex = lm[pt][0]-lm[INDEX_MCP][0], ey = lm[pt][1]-lm[INDEX_MCP][1], ez = lm[pt][2]-lm[INDEX_MCP][2];
            float proj = ex*lx+ey*ly+ez*lz;
            float px = ex-proj*lx, py = ey-proj*ly, pz = ez-proj*lz;
            totalDev += (float)Math.sqrt(px*px+py*py+pz*pz) / len;
        }
        return Math.max(0f, Math.min(1f, 1f - totalDev / 0.12f));
    }

    public static float indexPalmAlignmentAngle(float[][] lm) {
        float pmx = lm[MIDDLE_MCP][0]-lm[WRIST][0], pmy = lm[MIDDLE_MCP][1]-lm[WRIST][1], pmz = lm[MIDDLE_MCP][2]-lm[WRIST][2];
        float pmm = (float)Math.sqrt(pmx*pmx+pmy*pmy+pmz*pmz);
        if (pmm < 1e-6f) return 45f;
        pmx/=pmm; pmy/=pmm; pmz/=pmm;
        float idx = lm[INDEX_TIP][0]-lm[INDEX_MCP][0], idy = lm[INDEX_TIP][1]-lm[INDEX_MCP][1], idz = lm[INDEX_TIP][2]-lm[INDEX_MCP][2];
        float idm = (float)Math.sqrt(idx*idx+idy*idy+idz*idz);
        if (idm < 1e-6f) return 45f;
        idx/=idm; idy/=idm; idz/=idm;
        float dot = Math.max(-1f,Math.min(1f, pmx*idx+pmy*idy+pmz*idz));
        return (float)Math.toDegrees(Math.acos(dot));
    }

    public static float closedFingersFirmness(float[][] lm) {
        float avg = (jointAngle(lm, MIDDLE_MCP, MIDDLE_PIP, MIDDLE_DIP, true)
                + jointAngle(lm, RING_MCP,   RING_PIP,   RING_DIP,   true)
                + jointAngle(lm, PINKY_MCP,  PINKY_PIP,  PINKY_DIP,  true)) / 3f;
        return Math.max(0f, Math.min(1f, 1f - (avg - 60f) / 90f));
    }

    public static float middleFingerExtensionScore(float[][] lm) {
        return middleFingerExtensionScore(lm, !isPalmBackFacing(lm));
    }

    public static float middleFingerExtensionScore(float[][] lm, boolean useZ) {
        float range  = ANGLE_EXTENDED - ANGLE_CURL;
        float s0 = clamp01((jointAngle(lm, WRIST,      MIDDLE_MCP, MIDDLE_PIP, useZ)-ANGLE_CURL)/range);
        float s1 = clamp01((jointAngle(lm, MIDDLE_MCP, MIDDLE_PIP, MIDDLE_DIP, useZ)-ANGLE_CURL)/range);
        float s2 = clamp01((jointAngle(lm, MIDDLE_PIP, MIDDLE_DIP, MIDDLE_TIP, useZ)-ANGLE_CURL)/range);
        return 0.20f * s0 + 0.50f * s1 + 0.30f * s2;
    }

    public static float indexFingerExtensionScore(float[][] lm) {
        float range  = ANGLE_EXTENDED - ANGLE_CURL;
        float s0 = clamp01((jointAngle(lm, WRIST,     INDEX_MCP, INDEX_PIP, true)-ANGLE_CURL)/range);
        float s1 = clamp01((jointAngle(lm, INDEX_MCP, INDEX_PIP, INDEX_DIP, true)-ANGLE_CURL)/range);
        float s2 = clamp01((jointAngle(lm, INDEX_PIP, INDEX_DIP, INDEX_TIP, true)-ANGLE_CURL)/range);
        return 0.20f * s0 + 0.50f * s1 + 0.30f * s2;
    }

    public static float dist3d(float[][] lm, int a, int b) {
        float dx = lm[a][0]-lm[b][0], dy = lm[a][1]-lm[b][1], dz = lm[a][2]-lm[b][2];
        return (float)Math.sqrt(dx*dx+dy*dy+dz*dz);
    }

    public static float dist2d(float[][] lm, int a, int b) {
        float dx = lm[a][0]-lm[b][0], dy = lm[a][1]-lm[b][1];
        return (float)Math.sqrt(dx*dx+dy*dy);
    }

    private static float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }

    private HandFeatureExtractor() {}

    public static final class VelocityEstimator {
        private static final int N_TRACKED = 6;

        private static final int[] TRACKED_IDX = {0, 4, 8, 12, 16, 20};

        private float[][] prevLm = null;
        private long      prevMs = 0L;
        private final float[] lastVel = new float[N_TRACKED * 2];
        private float lastMotionEnergy = 0f;

        public void update(float[][] lm, long nowMs) {
            if (lm == null || lm.length < 21) return;

            if (prevLm == null) {
                prevLm = deepCopy(lm);
                prevMs = nowMs;
                return;
            }

            float dt    = Math.max(1f, nowMs - prevMs) / 1000f;
            float scale = palmScaleRobust(lm);
            if (scale < 1e-6f) scale = 1e-6f;

            float energySum = 0f;
            for (int i = 0; i < N_TRACKED; i++) {
                int j = TRACKED_IDX[i];
                float vx = (lm[j][0] - prevLm[j][0]) / (dt * scale);
                float vy = (lm[j][1] - prevLm[j][1]) / (dt * scale);
                lastVel[i * 2]     = vx;
                lastVel[i * 2 + 1] = vy;
                energySum += vx * vx + vy * vy;
            }
            lastMotionEnergy = (float) Math.sqrt(energySum / N_TRACKED);

            deepCopyInto(lm, prevLm);
            prevMs = nowMs;
        }

        public float[] getVelocityFeatures() {
            return lastVel.clone();
        }

        public float getLastMotionEnergy() {
            return lastMotionEnergy;
        }

        public boolean isMovingFast(float threshold) {
            return lastMotionEnergy > threshold;
        }

        public void reset() {
            prevLm = null;
            prevMs = 0L;
            java.util.Arrays.fill(lastVel, 0f);
            lastMotionEnergy = 0f;
        }

        private static float[][] deepCopy(float[][] src) {
            float[][] dst = new float[src.length][];
            for (int i = 0; i < src.length; i++) {
                dst[i] = src[i] != null ? src[i].clone() : new float[3];
            }
            return dst;
        }

        private static void deepCopyInto(float[][] src, float[][] dst) {
            int n = Math.min(src.length, dst.length);
            for (int i = 0; i < n; i++) {
                if (src[i] != null && dst[i] != null && src[i].length == dst[i].length) {
                    System.arraycopy(src[i], 0, dst[i], 0, src[i].length);
                }
            }
        }
    }

    private static final int[] TIPS  = {4, 8, 12, 16, 20};
    private static final int[] MCPS  = {1, 5, 9, 13, 17};

    private static final float MIN_DEFECT_DEPTH_RATIO = 0.08f;

    public static class HullFeatures {
        public final int   defectCount;

        public final float maxDefectDepth;

        public final float[] defectDepths;

        public final float hullAreaNorm;

        public final float hullPerimNorm;

        public final int   extendedTipCount;

        public HullFeatures(int defectCount, float maxDepth, float[] depths,
                            float areaNorm, float perimNorm, int extendedTips) {
            this.defectCount      = defectCount;
            this.maxDefectDepth   = maxDepth;
            this.defectDepths     = depths;
            this.hullAreaNorm     = areaNorm;
            this.hullPerimNorm    = perimNorm;
            this.extendedTipCount = extendedTips;
        }

        public static HullFeatures empty() {
            return new HullFeatures(0, 0f, new float[0], 0f, 0f, 0);
        }

        public int estimatedFingers() {
            return Math.max(extendedTipCount, defectCount + (defectCount > 0 ? 1 : 0));
        }

        @Override
        public String toString() {
            return "HullFeatures{defects=" + defectCount
                    + ", maxDepth=" + String.format("%.2f", maxDefectDepth)
                    + ", area=" + String.format("%.2f", hullAreaNorm)
                    + ", tips=" + extendedTipCount + "}";
        }
    }

    public static HullFeatures analyze(float[][] lm) {
        if (lm == null || lm.length < 21) return HullFeatures.empty();

        float palmLen = dist2d(lm, WRIST, 9);
        if (palmLen < 1e-4f) return HullFeatures.empty();

        float[] px = new float[21];
        float[] py = new float[21];
        for (int i = 0; i < 21; i++) {
            px[i] = lm[i][0];
            py[i] = lm[i][1];
        }

        int[] hull = grahamScan(px, py, 21);
        if (hull == null || hull.length < 3) return HullFeatures.empty();

        float area  = polygonArea(px, py, hull);
        float perim = polygonPerimeter(px, py, hull);
        float areaNorm  = area  / (palmLen * palmLen);
        float perimNorm = perim / palmLen;

        int extendedTips = 0;
        for (int tip : TIPS) {
            for (int h : hull) {
                if (h == tip) { extendedTips++; break; }
            }
        }

        float[] depths = computeDefects(px, py, hull, lm, palmLen);

        int cnt = 0;
        for (float d : depths) if (d >= MIN_DEFECT_DEPTH_RATIO) cnt++;

        float[] filteredDepths = new float[cnt];
        float maxDepth = 0f;
        int fi = 0;
        for (float d : depths) {
            if (d >= MIN_DEFECT_DEPTH_RATIO) {
                filteredDepths[fi++] = d;
                maxDepth = Math.max(maxDepth, d);
            }
        }

        for (int i = 1; i < filteredDepths.length; i++) {
            float key = filteredDepths[i];
            int j = i - 1;
            while (j >= 0 && filteredDepths[j] < key) {
                filteredDepths[j + 1] = filteredDepths[j]; j--;
            }
            filteredDepths[j + 1] = key;
        }

        return new HullFeatures(cnt, maxDepth, filteredDepths, areaNorm, perimNorm, extendedTips);
    }

    private static int[] grahamScan(float[] px, float[] py, int n) {
        int pivot = 0;
        for (int i = 1; i < n; i++) {
            if (py[i] > py[pivot] || (py[i] == py[pivot] && px[i] < px[pivot])) pivot = i;
        }

        final int p = pivot;
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        java.util.Arrays.sort(idx, (pa, pb) -> {
            if (pa == p) return -1;
            if (pb == p) return 1;
            float cross = hullCrossZ(px[p], py[p], px[pa], py[pa], px[pb], py[pb]);
            if (Math.abs(cross) < 1e-8f) {
                float da = hullDist2d(px[p], py[p], px[pa], py[pa]);
                float db = hullDist2d(px[p], py[p], px[pb], py[pb]);
                return Float.compare(da, db);
            }
            return cross > 0 ? -1 : 1;
        });

        int[] stack = new int[n];
        int   top   = -1;
        for (int i = 0; i < n; i++) {
            int ci = idx[i];
            while (top >= 1) {
                float cross = hullCrossZ(px[stack[top-1]], py[stack[top-1]],
                        px[stack[top]],   py[stack[top]],
                        px[ci], py[ci]);
                if (cross <= 0) top--; else break;
            }
            stack[++top] = ci;
        }
        return java.util.Arrays.copyOf(stack, top + 1);
    }

    private static float[] computeDefects(float[] px, float[] py, int[] hull,
                                          float[][] lm, float palmLen) {
        int hLen = hull.length;
        java.util.ArrayList<Float> defects = new java.util.ArrayList<>();

        int[] candidates = {1, 2, 3, 5, 6, 7, 9, 10, 11, 13, 14, 15, 17, 18, 19};

        for (int e = 0; e < hLen; e++) {
            int a = hull[e];
            int b = hull[(e + 1) % hLen];

            float ax = px[a], ay = py[a];
            float bx = px[b], by = py[b];

            float maxDist = 0f;
            int   maxIdx  = -1;

            for (int c : candidates) {
                boolean inHull = false;
                for (int h : hull) if (h == c) { inHull = true; break; }
                if (inHull) continue;

                float d = pointToSegmentDist(px[c], py[c], ax, ay, bx, by);
                if (d > maxDist) {
                    maxDist = d;
                    maxIdx  = c;
                }
            }

            if (maxIdx >= 0 && maxDist / palmLen >= MIN_DEFECT_DEPTH_RATIO / 2f) {
                defects.add(maxDist / palmLen);
            }
        }

        float[] result = new float[defects.size()];
        for (int i = 0; i < result.length; i++) result[i] = defects.get(i);
        return result;
    }

    public static boolean looksLikeOK(HullFeatures f) {
        return f.defectCount == 1
                && f.maxDefectDepth < 0.28f
                && f.maxDefectDepth > MIN_DEFECT_DEPTH_RATIO
                && f.extendedTipCount >= 2
                && f.hullAreaNorm > 0.3f;
    }

    public static boolean looksLikeFist(HullFeatures f) {
        return f.defectCount == 0 && f.hullAreaNorm < 0.55f;
    }

    public static boolean looksLikeOpenHand(HullFeatures f) {
        return f.defectCount >= 3 && f.hullAreaNorm > 0.8f;
    }

    public static boolean hullSuggestsHook(HullFeatures f) {
        return f.defectCount == 0
            && f.extendedTipCount <= 1
            && f.hullAreaNorm > 0.15f
            && f.hullAreaNorm < 0.52f;
    }

    @Deprecated
    public static boolean hullSuggestsGun(HullFeatures f) {
        return false;
    }

    private static float hullCrossZ(float ox, float oy, float ax, float ay, float bx, float by) {
        return (ax - ox) * (by - oy) - (ay - oy) * (bx - ox);
    }

    private static float hullDist2d(float ax, float ay, float bx, float by) {
        float dx = ax - bx, dy = ay - by;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private static float pointToSegmentDist(float px, float py,
                                            float ax, float ay,
                                            float bx, float by) {
        float abx = bx - ax, aby = by - ay;
        float len2 = abx * abx + aby * aby;
        if (len2 < 1e-10f) return hullDist2d(px, py, ax, ay);
        float t = ((px - ax) * abx + (py - ay) * aby) / len2;
        t = Math.max(0f, Math.min(1f, t));
        float cx = ax + t * abx, cy = ay + t * aby;
        return hullDist2d(px, py, cx, cy);
    }

    private static float polygonArea(float[] px, float[] py, int[] idx) {
        float area = 0f;
        int n = idx.length;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            area += px[idx[i]] * py[idx[j]];
            area -= py[idx[i]] * px[idx[j]];
        }
        return Math.abs(area) / 2f;
    }

    private static float polygonPerimeter(float[] px, float[] py, int[] idx) {
        float p = 0f;
        int n = idx.length;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            p += hullDist2d(px[idx[i]], py[idx[i]], px[idx[j]], py[idx[j]]);
        }
        return p;
    }
}
