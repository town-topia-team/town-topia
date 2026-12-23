package com.alex.test.village.villagers.druid;

import com.alex.test.animation.VillagerAnimationState;

import java.util.EnumMap;
import java.util.Map;

import static com.alex.test.animation.VillagerAnimationState.*;

/**
 * Where the druid's fists are in each of its own moves, so the magic can leave them (DruidEffects). Read off the clips by
 * tools/druid/Pack.java, which writes the table below: run it again when a clip changes. No Minecraft classes, for the tests.
 */
public final class DruidHands {
    /** Every second tick of a clip six characters: the left fist's right, up and back, then the right fist's. */
    private static final Map<VillagerAnimationState, String> PATHS = table();
    private static final int STEP_TICKS = 2, PER_SAMPLE = 6;
    /** The table holds -24 to 36 pixels, two thirds of a pixel a step. */
    private static final float REACH = 24;

    private DruidHands() {}

    /**
     * The middle of a fist, in pixels from its feet: to its right, up, and back (in front is below zero).
     * {@code tick} counts from the end of the clip's blend in; before that, the fist is where the clip begins. Null for
     * any clip that is not the druid's.
     */
    public static float[] at(VillagerAnimationState clip, float tick, boolean right) {
        String path = PATHS.get(clip);
        if (path == null || path.isEmpty()) return null;
        int length = cycleTicks(clip);
        float t = clip.isDruidLoop() && tick > 0 ? tick % length : Math.max(0, Math.min(length, tick));
        int samples = path.length() / PER_SAMPLE;
        float at = Math.min(t / STEP_TICKS, samples - 1);
        int from = (int) at, to = Math.min(from + 1, samples - 1);
        float[] fist = new float[3];
        for (int i = 0; i < 3; i++) {
            int c = i + (right ? 3 : 0);
            float a = value(path.charAt(from * PER_SAMPLE + c)), b = value(path.charAt(to * PER_SAMPLE + c));
            fist[i] = a + (b - a) * (at - from);
        }
        return fist;
    }

    private static float value(char c) {
        return (c - 35) / 1.5f - REACH;
    }

    private static Map<VillagerAnimationState, String> table() {
        Map<VillagerAnimationState, String> t = new EnumMap<>(VillagerAnimationState.class);
        // table
        t.put(DRUID_TREE_KNEEL,
                "=\\CQ[D=[BQZC=Z?QZA>X<QY>>V:QX=>V:QX;>U:QV9>V:PV8>U:PV8?V;PT7@V;PS6@V<PS6@V<PT8@V<PU:?V<PV:>X;PV:=Y<PW9>Y;OX9>Y;OX9");
        t.put(DRUID_TREE_COAX,
                "@W6NU8AV5MS7AV4MS6AU4MR5BT3LQ4BT3LQ4BT3LQ4BU3LR4BU3MR4BU3MS4BU4MT5AV4MU5AV4MV5AW4LW5AW5MX5AX5MY5AX5MZ5AX5M[5AX5M[5AX5M[5@X5MZ5@W5MW5@U6NU6?U7LW4?U7LX4@U6MU5BY4NV7AV5NU7@U6NU6?X9M[5?W9M]5@W9M[5@V;NY8AW=OY:AW=OX:AW=OX:AW=OX:AV;OX:@W9NW9@W7NV9@W6NU8");
        t.put(DRUID_TREE_WHISPER,
                "?U5RX4?T5QY2>T5O[1>T4NZ0>S4MZ0>S4MY0>T4NZ0?T5MY0?T5MZ/?S4N[/?R3MX/?R3MY/>S3MY/>S4NY/>T4N[0>T4O[0>S3SY3>S3UU7?S2RT:?R2PT=?R2OT>?R2OT>?R1OS>?R1OS>?R1OS=?R1OS=?S2OS=?T3PT<?V5PT<?W6PU;?W6PU:?W6PU:?W6PU:?X7PV:?X7PV:?X7OV:@W6OU:");
        t.put(DRUID_TREE_SOIL,
                "@V5TO:@V5UL:@U5VK:@U5UK:@T5RL9>T5NL8<R8NL8;N:NO79L8MR6:L7MT6=L6MT6@L6MT6?N8NT7@R8NR8@T5OL9@U5ON9@V5OT8@U5NR8@T5ML8@T5NL8@T5NL8@U6OL9@V8OO:@W:OS9@X;OV9@X;OV:@X;OV:@X;OV:@X;OV:@X;OV:@X;OV:@X:OV9@X9OV9");
        t.put(DRUID_TREE_RISE,
                "@W<MR5?W<LR5>W;LS5>W;LS5>W;LR5?W;LS5@V;MS5AV:MT5@V5MU5AY7NY6A^8O]9Aa:N_=Ac;M`@Bd=N`@Bd=M_@Bc=M^?Ab<M\\>@a:MZ=?_9NX<");
        t.put(DRUID_TREE_DRAW,
                "=W8MP8=V9MO7=U:MO7>V:MQ8>Y:OU9>[9PY9>^9P]:?_9P`;>_8Pb;?^7Ob;?]6Ob:AZ6Oa:AX6O`:AY7N`;AX7N`:AX7N`:AY7Oa9@Y7Na9@[8Nb9@]8Oc9@^9Nc9@`9Nb:@c:Nb:Ae;Nb;Af=Mb<Bh>Mb<Bi?Mb<Bh>Mb=Bh>Mc=Bh>Mc<Bh>Lc;Af=Lb:@a;M_9?]9N[7>Y7OV6>Y8OR7>Y8NR9>Y8NR9=Y8MR9=Y8MQ8=W8MP8");
        t.put(DRUID_TREE_SWAY,
                "CS<MQ@CS=MQADU=MS@DX;NV?D\\:NY>D`:M\\=Ce;M_=?i=Mb==k?Oc=:jASa>9hAU_?7gBT_A3eCP`D1dDOaF/dDMaG.bELaH-bFKbI-bELaI/cDMbG4eAS`C:f?W]?=g>Y[=?iBZ\\@BkH\\]DDmM^\\HAjM\\\\I:`FYYG9^DWYF8_CVZE8`CVZE9_CWZE9_CW[E9aBV]C:dAU_A:gAS`@:hAQa@9hBOb?9gBOb>9gBNa;8fAMb;8fAN`;9d@N_;9a?N^::]>N\\9;Z>NZ9");
        t.put(DRUID_TREE_BREATHER,
                "=W>LVD=W?LVC>XANWB>[BTYE?\\CU\\J?]DP]N>\\EO\\N?[EO[O?YCO\\O@YAP]O@\\BO^O?\\DO^O?[AO\\O?]<P\\O@h<O^N>l@P^N=k@O^N=k>O^N:g<O^N:_>O^M;\\?O^N<[AO^N=Z@O]M?[<O]L@\\;O]L@\\;O]K@\\:P]K@`;S\\I@a<T\\F>_=S\\B>]=QZ?=]<PX==]:OX;");
        t.put(DRUID_TREE_BURST,
                "@P9MN8@P9MO8AP8MP7AQ7MQ8AP7MQ8AP7MQ8AP7MP7AN7MN7AM8MM8AM8ML8@Q8MO9=_7P[78o<Tj97uDWtA7tGXtF8nMXnI8fFXcE;[DUYE=\\GTYM=[KTZO=ZJTYM>ZITYM>\\JTZN>\\JTZN>[JTYM");
        t.put(DRUID_TREE_PROUD,
                "=]CR]E<]BR\\E<^AR\\E;^@R\\F;_@R\\F:`@Q\\F:bAP\\G9aBO[G:`COZG;_COZG;_DOZG;`DO[G;`DO[G;`DO[G;`DO[F;`DO[G;`DO[G;`DO[G;_DO[G;_EO[E;^EO[D;^FM_@;^GLb?;]GI_@<^GK`@=_GO`@>_FR]C=_FR]F=^FR]G");
        t.put(DRUID_MINE_BRACE,
                "A[KTZC>ZFRZD;X?OYD:X>NYD=XAPXC?V>PT?@[>OX>@[7OY;@[1OX4@[/OW3@Z/OW2@Z.OW2@Y.OW1?Z5PX8@Z=RVC?X;RUB?W:QU@?Y:QV@?[;QYA?\\=Q[C?^@R\\F");
        t.put(DRUID_MINE_HAUL,
                "AX.QWCAX2RWC@Y;RXB>YFQ[A=ZMP^A=YKN]:<XELY/<WALX,<WAMX.<XAOY7=[BPZA?]CQYJ@^DQYQ@^DQYQ@^?QYOA]8RXJAZ0QXDBX-QXBBX-QXC");
        t.put(DRUID_MINE_SLAM,
                "9Q7OS7:M8JO5;N8JP6>R8OR:DW:VV@I\\=\\YIM_A`^QPbC_cWQbD^fYRdC\\f[Kb7\\bC>\\*O\\)>[,OY-?[*OZ*?[)OZ*?\\.P[/?]5P\\8?];P]>");
        t.put(DRUID_MINE_SHRUG,
                "=T@OX<=UAO[@=WCOZG?WCPUI?YARTE?[BRUC>[ERVC>WIQWD=VEOWA>YEPYD?XFQXF?UBPUD>T<PU>>V<PW@?X=PXB");
        t.put(DRUID_PIT_SCOOP,
                "BV3PUBCO7QR@EL;PK>GK=OK=GK=MK<FM<ML<FW;NZ<G^>O`@G]=O]@F^:N^<@\\2KZ/>X0KT/>X1KU0?X4MV4@Y8OX:@W9OV?AU:OUAAU:OUAAV4PVA");
        t.put(DRUID_PIT_TAMP,
                "@[<M[<AZ<MZ;AW:LW9AW:LW9AW:MY:@[>O^>@_@PaB?aAPcD?aBPcD?a@OcA@[4L\\5@S/MQ1@Q/MO0@X3NX4@S0MP2@V2NU5@Y6OX:@[:PZ?");
        // end of table
        return t;
    }
}
