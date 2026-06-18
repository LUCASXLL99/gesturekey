package com.gesturekey;

public final class GestureBinding {
    public enum Tier {
        CONTROL,
        COMMAND,
        MODE,
        CHAR
    }

    public enum TriggerMode {
        ON_STABLE,
        ON_HOLD_REPEAT,
        CONTINUOUS
    }

    public enum Layer {
        BASE(0),
        SHIFT(1),
        CAPS(2),
        NUM(3),
        SYM(4);

        public final int idx;
        Layer(int i) { this.idx = i; }
        public static final int COUNT = 5;
    }

    public static final class GestureAction {
        public enum Type {
            NONE,
            CHAR,
            SPACE,
            BACKSPACE,
            DELETE_WORD,
            ENTER,
            CURSOR_UP,
            CURSOR_DOWN,
            CURSOR_LEFT,
            CURSOR_RIGHT,
            SELECT_LEFT,
            SELECT_RIGHT,
            SELECT_ALL,
            LAYER_SHIFT,
            LAYER_CAPS,
            LAYER_NUM,
            LAYER_SYM,
            LAYER_BASE,
            COPY,
            PASTE,
            CUT,
        }

        public final Type   type;
        public final char   ch;

        private GestureAction(Type type, char ch) {
            this.type = type;
            this.ch   = ch;
        }

        public static GestureAction of(Type type)   { return new GestureAction(type, '\0'); }
        public static GestureAction ch(char c)      { return new GestureAction(Type.CHAR, c); }
        public static GestureAction none()          { return new GestureAction(Type.NONE, '\0'); }
    }

    public final int           gestureId;
    public final Tier          tier;
    public final TriggerMode   triggerMode;
    public final long          holdDelayMs;
    public final long          repeatRateMs;
    public final GestureAction[] actions;

    private GestureBinding(Builder b) {
        this.gestureId    = b.gestureId;
        this.tier         = b.tier;
        this.triggerMode  = b.triggerMode;
        this.holdDelayMs  = b.holdDelayMs;
        this.repeatRateMs = b.repeatRateMs;
        this.actions      = b.actions;
    }

    public GestureAction actionFor(Layer layer) {
        GestureAction a = actions[layer.idx];
        if (a == null || a.type == GestureAction.Type.NONE) {
            a = actions[Layer.BASE.idx];
        }
        return a != null ? a : GestureAction.none();
    }

    public static class Builder {
        private final int gestureId;
        private Tier        tier        = Tier.CHAR;
        private TriggerMode triggerMode = TriggerMode.ON_STABLE;
        private long        holdDelayMs  = 500L;
        private long        repeatRateMs = 80L;
        private final GestureAction[] actions = new GestureAction[Layer.COUNT];

        public Builder(int gestureId) {
            this.gestureId = gestureId;
            for (int i = 0; i < Layer.COUNT; i++) actions[i] = GestureAction.none();
        }

        public Builder tier(Tier t)          { this.tier        = t;  return this; }
        public Builder trigger(TriggerMode m){ this.triggerMode  = m;  return this; }
        public Builder holdDelay(long ms)    { this.holdDelayMs  = ms; return this; }
        public Builder repeatRate(long ms)   { this.repeatRateMs = ms; return this; }

        public Builder base(GestureAction a)  { actions[Layer.BASE.idx]  = a; return this; }
        public Builder shift(GestureAction a) { actions[Layer.SHIFT.idx] = a; return this; }
        public Builder caps(GestureAction a)  { actions[Layer.CAPS.idx]  = a; return this; }
        public Builder num(GestureAction a)   { actions[Layer.NUM.idx]   = a; return this; }
        public Builder sym(GestureAction a)   { actions[Layer.SYM.idx]   = a; return this; }

        public Builder allLayers(GestureAction a) {
            for (int i = 0; i < Layer.COUNT; i++) actions[i] = a;
            return this;
        }

        public GestureBinding build() { return new GestureBinding(this); }
    }
}
