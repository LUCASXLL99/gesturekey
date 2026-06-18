package com.gesturekey;

final class Vec3 {
    public static final Vec3 ZERO = new Vec3(0f, 0f, 0f);
    public static final Vec3 X    = new Vec3(1f, 0f, 0f);
    public static final Vec3 Y    = new Vec3(0f, 1f, 0f);
    public static final Vec3 Z    = new Vec3(0f, 0f, 1f);

    public final float x, y, z;

    public Vec3(float x, float y, float z) {
        this.x = x; this.y = y; this.z = z;
    }

    public static Vec3 of(float[][] lm, int i) {
        return new Vec3(lm[i][0], lm[i][1], lm[i][2]);
    }

    public static Vec3 between(float[][] lm, int a, int b) {
        return new Vec3(lm[b][0]-lm[a][0], lm[b][1]-lm[a][1], lm[b][2]-lm[a][2]);
    }

    public Vec3 add(Vec3 o)     { return new Vec3(x+o.x, y+o.y, z+o.z); }
    public Vec3 sub(Vec3 o)     { return new Vec3(x-o.x, y-o.y, z-o.z); }
    public Vec3 scale(float s)  { return new Vec3(x*s, y*s, z*s); }
    public Vec3 negate()        { return new Vec3(-x, -y, -z); }

    public float dot(Vec3 o) { return x*o.x + y*o.y + z*o.z; }

    public Vec3 cross(Vec3 o) {
        return new Vec3(y*o.z - z*o.y, z*o.x - x*o.z, x*o.y - y*o.x);
    }

    public float norm()   { return (float)Math.sqrt(x*x + y*y + z*z); }
    public float normSq() { return x*x + y*y + z*z; }

    public Vec3 normalized() {
        float n = norm();
        return n > 1e-9f ? new Vec3(x/n, y/n, z/n) : ZERO;
    }

    public float projectOnto(Vec3 axis) {
        float na = axis.norm();
        return na < 1e-9f ? 0f : dot(axis) / na;
    }

    public Vec3 projectOntoPlane(Vec3 normal) {
        Vec3 n = normal.normalized();
        return sub(n.scale(dot(n)));
    }

    public float angleDeg(Vec3 o) {
        float na = norm(), nb = o.norm();
        if (na < 1e-9f || nb < 1e-9f) return 0f;
        float cos = Math.max(-1f, Math.min(1f, dot(o) / (na * nb)));
        return (float)Math.toDegrees(Math.acos(cos));
    }

    public float signedAngleDeg(Vec3 o, Vec3 axis) {
        float unsigned = angleDeg(o);
        return cross(o).dot(axis) >= 0 ? unsigned : -unsigned;
    }

    public float dist(Vec3 o)   { return sub(o).norm(); }
    public float distSq(Vec3 o) { float dx=x-o.x, dy=y-o.y, dz=z-o.z; return dx*dx+dy*dy+dz*dz; }

    public Vec3 lerp(Vec3 o, float t) {
        float s = 1f - t;
        return new Vec3(s*x + t*o.x, s*y + t*o.y, s*z + t*o.z);
    }

    public Vec3 reflect(Vec3 normal) {
        Vec3 n = normal.normalized();
        return sub(n.scale(2f * dot(n)));
    }

    public Vec3 rotate(Vec3 axis, float angDeg) {
        float rad = (float)(angDeg * Math.PI / 180.0);
        float cos = (float)Math.cos(rad), sin = (float)Math.sin(rad);
        Vec3 a = axis.normalized();
        return scale(cos).add(a.cross(this).scale(sin)).add(a.scale(a.dot(this) * (1f - cos)));
    }

    public Vec3 xy() { return new Vec3(x, y, 0f); }

    public static Vec3 centroid(float[][] lm, int[] indices) {
        float sx=0, sy=0, sz=0;
        for (int i : indices) { sx+=lm[i][0]; sy+=lm[i][1]; sz+=lm[i][2]; }
        float n = indices.length;
        return new Vec3(sx/n, sy/n, sz/n);
    }

    public static float[][] crossCovariance3D(float[][] setA, float[][] setB) {
        int n = Math.min(setA.length, setB.length);
        float[][] C = new float[3][3];
        for (int k = 0; k < n; k++)
            for (int i = 0; i < 3; i++)
                for (int j = 0; j < 3; j++)
                    C[i][j] += setA[k][i] * setB[k][j];
        float inv = n > 0 ? 1f/n : 1f;
        for (int i=0;i<3;i++) for (int j=0;j<3;j++) C[i][j]*=inv;
        return C;
    }

    @Override public String toString() { return String.format("Vec3(%.4f, %.4f, %.4f)", x, y, z); }
    @Override public boolean equals(Object o) {
        if (!(o instanceof Vec3)) return false;
        Vec3 v = (Vec3)o; return x==v.x && y==v.y && z==v.z;
    }
    @Override public int hashCode() {
        int r = Float.floatToIntBits(x);
        r = 31*r + Float.floatToIntBits(y);
        r = 31*r + Float.floatToIntBits(z);
        return r;
    }
}

final class Mat2 {
    public final float m00, m01, m10, m11;

    public Mat2(float m00, float m01, float m10, float m11) {
        this.m00=m00; this.m01=m01; this.m10=m10; this.m11=m11;
    }

    public static final Mat2 IDENTITY = new Mat2(1,0,0,1);
    public static final Mat2 ZERO     = new Mat2(0,0,0,0);

    public Mat2 add(Mat2 o) { return new Mat2(m00+o.m00, m01+o.m01, m10+o.m10, m11+o.m11); }
    public Mat2 sub(Mat2 o) { return new Mat2(m00-o.m00, m01-o.m01, m10-o.m10, m11-o.m11); }
    public Mat2 scale(float s) { return new Mat2(m00*s, m01*s, m10*s, m11*s); }

    public Mat2 mul(Mat2 o) {
        return new Mat2(
            m00*o.m00 + m01*o.m10, m00*o.m01 + m01*o.m11,
            m10*o.m00 + m11*o.m10, m10*o.m01 + m11*o.m11);
    }

    public float[] mulVec(float x, float y) { return new float[]{ m00*x + m01*y, m10*x + m11*y }; }
    public Mat2 transpose() { return new Mat2(m00, m10, m01, m11); }
    public float det()   { return m00*m11 - m01*m10; }
    public float trace() { return m00 + m11; }

    public Mat2 inv() {
        float d = det();
        if (Math.abs(d) < 1e-9f) return ZERO;
        float id = 1f / d;
        return new Mat2(m11*id, -m01*id, -m10*id, m00*id);
    }

    public float normF() { return (float)Math.sqrt(m00*m00 + m01*m01 + m10*m10 + m11*m11); }

    public static final class SVDResult {
        public final Mat2  U;
        public final float s0, s1;
        public final Mat2  V;
        SVDResult(Mat2 U, float s0, float s1, Mat2 V) { this.U=U; this.s0=s0; this.s1=s1; this.V=V; }
        public float rotationAngleDeg() { return (float)Math.toDegrees(Math.atan2(U.m10, U.m00)); }
    }

    public SVDResult svd() {
        float b00 = m00*m00 + m10*m10;
        float b01 = m00*m01 + m10*m11;
        float b11 = m01*m01 + m11*m11;

        float theta;
        if (Math.abs(b01) < 1e-10f && Math.abs(b00 - b11) < 1e-10f) theta = 0f;
        else theta = 0.5f * (float)Math.atan2(2f * b01, b00 - b11);

        float cv = (float)Math.cos(theta), sv = (float)Math.sin(theta);
        Mat2 V = new Mat2(cv, -sv, sv, cv);

        float d00 = b00*cv*cv + 2f*b01*cv*sv + b11*sv*sv;
        float d11 = b00*sv*sv - 2f*b01*cv*sv + b11*cv*cv;
        if (d00 < d11) { V = new Mat2(sv, cv, -cv, sv); float tmp = d00; d00 = d11; d11 = tmp; }

        float s0 = d00 > 0 ? (float)Math.sqrt(d00) : 0f;
        float s1 = d11 > 0 ? (float)Math.sqrt(d11) : 0f;
        Mat2 MV = mul(V), U;

        if (s0 < 1e-10f) {
            U = IDENTITY;
        } else if (s1 < 1e-10f) {
            float u00 = MV.m00/s0, u10 = MV.m10/s0;
            float norm = (float)Math.sqrt(u00*u00 + u10*u10);
            if (norm > 1e-9f) { u00/=norm; u10/=norm; }
            U = new Mat2(u00, -u10, u10, u00);
        } else {
            U = new Mat2(MV.m00/s0, MV.m01/s1, MV.m10/s0, MV.m11/s1);
        }

        if (U.det() < 0) { U = new Mat2(U.m00, -U.m01, U.m10, -U.m11); s1 = -s1; }
        return new SVDResult(U, s0, s1, V);
    }

    public static float[] rigidTransform2D(float[] srcX, float[] srcY,
                                           float[] dstX, float[] dstY, float[] weights) {
        int n = srcX.length;
        if (n < 2) return new float[]{1f, 0f, 0f, 0f};

        float wSum=0f, csx=0f, csy=0f, cdx=0f, cdy=0f;
        for (int i=0; i<n; i++) {
            float w = weights != null ? weights[i] : 1f;
            wSum += w; csx += w*srcX[i]; csy += w*srcY[i]; cdx += w*dstX[i]; cdy += w*dstY[i];
        }
        if (wSum < 1e-9f) return new float[]{1f, 0f, 0f, 0f};
        csx/=wSum; csy/=wSum; cdx/=wSum; cdy/=wSum;

        float h00=0f, h01=0f, h10=0f, h11=0f;
        for (int i=0; i<n; i++) {
            float w = weights != null ? weights[i] : 1f;
            float ax = srcX[i]-csx, ay = srcY[i]-csy;
            float bx = dstX[i]-cdx, by = dstY[i]-cdy;
            h00 += w*ax*bx; h01 += w*ax*by; h10 += w*ay*bx; h11 += w*ay*by;
        }

        SVDResult svd = new Mat2(h00, h01, h10, h11).svd();
        Mat2 R = svd.V.mul(svd.U.transpose());
        if (R.det() < 0f) {
            Mat2 Vc = new Mat2(svd.V.m00, -svd.V.m01, svd.V.m10, -svd.V.m11);
            R = Vc.mul(svd.U.transpose());
        }

        float cosT = R.m00, sinT = R.m10;
        float tx = cdx - (cosT*csx - sinT*csy);
        float ty = cdy - (sinT*csx + cosT*csy);
        return new float[]{ cosT, sinT, tx, ty };
    }

    @Override public String toString() {
        return String.format("Mat2[[%.4f, %.4f],[%.4f, %.4f]]", m00, m01, m10, m11);
    }
}

final class Quaternion {
    public static final Quaternion IDENTITY = new Quaternion(1f, 0f, 0f, 0f);

    public final float w, x, y, z;

    public Quaternion(float w, float x, float y, float z) {
        this.w=w; this.x=x; this.y=y; this.z=z;
    }

    public static Quaternion fromAxisAngle(Vec3 axis, float angleDeg) {
        float rad = (float)(angleDeg * Math.PI / 180.0);
        float half = rad * 0.5f, s = (float)Math.sin(half);
        Vec3 n = axis.normalized();
        return new Quaternion((float)Math.cos(half), n.x*s, n.y*s, n.z*s);
    }

    public static Quaternion fromTwoVectors(Vec3 from, Vec3 to) {
        Vec3 a = from.normalized(), b = to.normalized();
        float dot = Math.max(-1f, Math.min(1f, a.dot(b)));
        if (dot > 0.9999f) return IDENTITY;
        if (dot < -0.9999f) {
            Vec3 perp = Math.abs(a.x) < 0.9f
                ? a.cross(Vec3.X).normalized() : a.cross(Vec3.Y).normalized();
            return fromAxisAngle(perp, 180f);
        }
        return fromAxisAngle(a.cross(b).normalized(), (float)Math.toDegrees(Math.acos(dot)));
    }

    public static Quaternion fromRotationMatrix(float[][] R) {
        float t = R[0][0] + R[1][1] + R[2][2];
        float w, x, y, z, s;
        if (t > 0f) {
            s = 0.5f / (float)Math.sqrt(t + 1f);
            w = 0.25f/s; x=(R[2][1]-R[1][2])*s; y=(R[0][2]-R[2][0])*s; z=(R[1][0]-R[0][1])*s;
        } else if (R[0][0] > R[1][1] && R[0][0] > R[2][2]) {
            s = 2f*(float)Math.sqrt(1f+R[0][0]-R[1][1]-R[2][2]);
            w=(R[2][1]-R[1][2])/s; x=0.25f*s; y=(R[0][1]+R[1][0])/s; z=(R[0][2]+R[2][0])/s;
        } else if (R[1][1] > R[2][2]) {
            s = 2f*(float)Math.sqrt(1f+R[1][1]-R[0][0]-R[2][2]);
            w=(R[0][2]-R[2][0])/s; x=(R[0][1]+R[1][0])/s; y=0.25f*s; z=(R[1][2]+R[2][1])/s;
        } else {
            s = 2f*(float)Math.sqrt(1f+R[2][2]-R[0][0]-R[1][1]);
            w=(R[1][0]-R[0][1])/s; x=(R[0][2]+R[2][0])/s; y=(R[1][2]+R[2][1])/s; z=0.25f*s;
        }
        return new Quaternion(w, x, y, z).normalized();
    }

    public static Quaternion fromPalmLandmarks(float[][] lm) {
        Vec3 origin = Vec3.of(lm, 0), mid = Vec3.of(lm, 9);
        Vec3 idx = Vec3.of(lm, 5), pinky = Vec3.of(lm, 17);
        Vec3 axX = mid.sub(origin).normalized();
        Vec3 normal = idx.sub(origin).cross(pinky.sub(origin)).normalized();
        Vec3 axY = normal.cross(axX).normalized();
        Vec3 axZ = axX.cross(axY).normalized();
        float[][] R = {
            { axX.x, axY.x, axZ.x },
            { axX.y, axY.y, axZ.y },
            { axX.z, axY.z, axZ.z }
        };
        return fromRotationMatrix(R);
    }

    public float normSq()  { return w*w + x*x + y*y + z*z; }
    public float norm()    { return (float)Math.sqrt(normSq()); }

    public Quaternion normalized() {
        float n = norm();
        return n > 1e-9f ? new Quaternion(w/n, x/n, y/n, z/n) : IDENTITY;
    }

    public Quaternion conjugate() { return new Quaternion(w, -x, -y, -z); }

    public Quaternion inverse() {
        float ns = normSq();
        return ns > 1e-9f ? new Quaternion(w/ns, -x/ns, -y/ns, -z/ns) : IDENTITY;
    }

    public Quaternion mul(Quaternion q) {
        return new Quaternion(
            w*q.w - x*q.x - y*q.y - z*q.z,
            w*q.x + x*q.w + y*q.z - z*q.y,
            w*q.y - x*q.z + y*q.w + z*q.x,
            w*q.z + x*q.y - y*q.x + z*q.w);
    }

    public Vec3 rotate(Vec3 v) {
        Vec3 qv = new Vec3(x, y, z);
        Vec3 t  = qv.cross(v).scale(2f);
        return v.add(t.scale(w)).add(qv.cross(t));
    }

    public static Quaternion slerp(Quaternion p, Quaternion q, float t) {
        float dot = p.w*q.w + p.x*q.x + p.y*q.y + p.z*q.z;
        Quaternion qc = dot < 0 ? new Quaternion(-q.w,-q.x,-q.y,-q.z) : q;
        dot = Math.abs(dot);
        if (dot > 0.9995f) {
            return new Quaternion(
                p.w + t*(qc.w-p.w), p.x + t*(qc.x-p.x),
                p.y + t*(qc.y-p.y), p.z + t*(qc.z-p.z)).normalized();
        }
        float theta = (float)Math.acos(Math.min(dot, 1f));
        float sinT  = (float)Math.sin(theta);
        float s0    = (float)Math.sin((1f-t)*theta) / sinT;
        float s1    = (float)Math.sin(t*theta)       / sinT;
        return new Quaternion(s0*p.w+s1*qc.w, s0*p.x+s1*qc.x, s0*p.y+s1*qc.y, s0*p.z+s1*qc.z);
    }

    public float[] toEulerDegZYX() {
        float sinrCosp = 2f*(w*x + y*z), cosrCosp = 1f - 2f*(x*x + y*y);
        float roll = (float)Math.toDegrees(Math.atan2(sinrCosp, cosrCosp));
        float sinp = 2f*(w*y - z*x);
        float pitch = Math.abs(sinp) >= 1f
            ? (float)Math.copySign(90.0, sinp)
            : (float)Math.toDegrees(Math.asin(sinp));
        float sinyCosp = 2f*(w*z + x*y), cosyCosp = 1f - 2f*(y*y + z*z);
        float yaw = (float)Math.toDegrees(Math.atan2(sinyCosp, cosyCosp));
        return new float[]{ yaw, pitch, roll };
    }

    public float[] toAxisAngle() {
        Quaternion qn = normalized();
        float angle = 2f*(float)Math.toDegrees(Math.acos(Math.max(-1f, Math.min(1f, qn.w))));
        float s = (float)Math.sqrt(1f - qn.w*qn.w);
        if (s < 1e-9f) return new float[]{1f, 0f, 0f, 0f};
        return new float[]{ qn.x/s, qn.y/s, qn.z/s, angle };
    }

    public float angularDistanceDeg(Quaternion o) {
        float dot = Math.abs(w*o.w + x*o.x + y*o.y + z*o.z);
        return 2f*(float)Math.toDegrees(Math.acos(Math.max(-1f, Math.min(1f, dot))));
    }

    public float[] toArray() { return new float[]{ w, x, y, z }; }
    public static Quaternion fromArray(float[] a) { return new Quaternion(a[0], a[1], a[2], a[3]); }

    public float palmFacingScore() {
        Vec3 palmZ = rotate(Vec3.Z);
        return Math.max(0f, Math.min(1f, (-palmZ.z + 1f) * 0.5f));
    }

    @Override public String toString() {
        return String.format("Quat(w=%.3f, x=%.3f, y=%.3f, z=%.3f)", w, x, y, z);
    }
}
