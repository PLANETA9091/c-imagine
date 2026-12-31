package dev.cim.hud;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;

/**
 * CIMG ABI2 source facts only. Sends native map packet palette bytes, not
 * final text, slot hit, material color, selected glyph/model, or rendered
 * pixels. The stock client computes those from the compiled source programs.
 * One immutable page suffix and one raw source session per viewer.
 */
public final class NativeGuiRawPage {
    public static final int PAGE_BYTES = 16_384, MUTABLE_END = 387, SLOT_COUNT = 46;
    public static final int MAGIC = 0x43494d47, ABI = 2, HEADER_WORDS = 13;
    private static final long U32 = 0xffffffffL;
    private final byte[] palette, immutableTemplate;
    private final int[] inverse = new int[256];
    private final int generation24, programs;
    private final Map<String, Integer> sourceIdentityTags;
    private final Map<Integer, String> knownTagOwner = new HashMap<>();

    public record StackFact(String sourceNamespacedIdentity, int count, boolean rawComponentsNonempty) {
        public StackFact { Objects.requireNonNull(sourceNamespacedIdentity); }
    }

    /** Source raw component mode is empty/not-empty authority only; unknown
     * source nonempty component models are explicitly refused by the client. */
    public record SourceFacts(int programId, long sourceSequence, int sourceLogicalWidth,
                              int sourceLogicalHeight, int sourceMouseX, int sourceMouseY,
                              boolean active, boolean carriedItemNonempty, StackFact[] stacks) {
        public SourceFacts { stacks = stacks.clone(); }
        @Override public StackFact[] stacks() { return stacks.clone(); }
    }

    public NativeGuiRawPage(byte[] packetPalette192, byte[] template, int gen24,
                            int sourcePrograms, Map<String, Integer> sourceTags) {
        if (packetPalette192.length != 192 || template.length != PAGE_BYTES
                || gen24 < 0 || gen24 > 0xffffff || sourcePrograms < 1 || sourcePrograms > 255) {
            throw new IllegalArgumentException("Invalid immutable CIMG authority");
        }
        palette = packetPalette192.clone(); immutableTemplate = template.clone();
        generation24 = gen24; programs = sourcePrograms;
        Arrays.fill(inverse, -1);
        for (int i = 0; i < palette.length; i++) {
            int b = Byte.toUnsignedInt(palette[i]);
            if (inverse[b] != -1) throw new IllegalArgumentException("Duplicate native packet color");
            inverse[b] = i;
        }
        sourceIdentityTags = Map.copyOf(sourceTags);
        sourceIdentityTags.forEach((name, tag) -> {
            if (!name.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+") || tag != tag24(name)
                    || tag == 0 || knownTagOwner.put(tag, name) != null) {
                throw new IllegalArgumentException("Source identity collision or authority mismatch");
            }
        });
        validate(template);
    }

    private static int tag24(String s) {
        try {
            byte[] b = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            return Byte.toUnsignedInt(b[0]) << 16 | Byte.toUnsignedInt(b[1]) << 8 | Byte.toUnsignedInt(b[2]);
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }

    private int sourceTag(String id) {
        Integer known = sourceIdentityTags.get(id);
        if (known != null) return known;
        // An unknown source model must never alias the known admitted raw
        // source identity. Zero dispatch is explicit unresolved, not a fake item.
        return 0;
    }

    private int symbol(byte[] p, int at) {
        int n = inverse[Byte.toUnsignedInt(p[at])];
        if (n < 0) throw new IllegalArgumentException("Non-native CIMG map palette byte");
        return n;
    }

    private long word(byte[] p, int at) {
        long n = 0;
        for (int j = 0; j < 5; j++) {
            n = n * 192 + symbol(p, at + j);
            if (n > U32) throw new IllegalArgumentException("CIMG word overflow");
        }
        return n;
    }

    private void word(byte[] p, int at, long n) {
        if (n < 0 || n > U32) throw new IllegalArgumentException("CIMG word extent");
        for (int j = 4; j >= 0; j--) { p[at+j] = palette[(int)(n % 192)]; n /= 192; }
        if (n != 0) throw new IllegalArgumentException("CIMG word extent");
    }

    private static int fnv(int h, long w) { return (h ^ (int)w) * 0x01000193; }

    private long checksum(byte[] raw) {
        int h = 0x811c9dc5;
        for (int i=0; i<12; i++) h = fnv(h,word(raw,i*5));
        for (int i=65; i<MUTABLE_END; i++) h=fnv(h,symbol(raw,i));
        return Integer.toUnsignedLong(h);
    }

    public byte[] encode(SourceFacts f) {
        if (f.programId()<0 || f.programId()>=programs || f.sourceSequence()<=0 || f.sourceSequence()>U32
                || f.sourceLogicalWidth()<176 || f.sourceLogicalWidth()>8192
                || f.sourceLogicalHeight()<201 || f.sourceLogicalHeight()>8192
                || f.sourceMouseX()<0 || f.sourceMouseX()>=f.sourceLogicalWidth()
                || f.sourceMouseY()<0 || f.sourceMouseY()>=f.sourceLogicalHeight()
                || f.stacks().length!=SLOT_COUNT) throw new IllegalArgumentException("Source GUI facts out of admitted ABI");
        byte[] raw=immutableTemplate.clone(); int flags=(f.active()?1:0)|(f.carriedItemNonempty()?2:0);
        long[] h={MAGIC,ABI,generation24,f.programId(),f.sourceSequence(),f.sourceLogicalWidth(),
                f.sourceLogicalHeight(),f.sourceMouseX(),f.sourceMouseY(),1,SLOT_COUNT,flags};
        for(int i=0;i<h.length;i++) word(raw,i*5,h[i]);
        StackFact[] stacks=f.stacks();
        for(int i=0;i<SLOT_COUNT;i++){
            StackFact stack=Objects.requireNonNull(stacks[i]);
            if(stack.count()<0||stack.count()>=192)throw new IllegalArgumentException("Source raw stack count extent");
            raw[65+i]=palette[stack.count()];
            word(raw,111+i*6,sourceTag(stack.sourceNamespacedIdentity()));
            raw[111+i*6+5]=palette[stack.rawComponentsNonempty()?1:0];
        }
        word(raw,60,checksum(raw));
        validate(raw);return raw;
    }

    /** Preserve all original source facts; only modal active bit and checksum
     * change. Inactive registered pages cannot write a visible raw strip. */
    public byte[] setActive(byte[] current,boolean active){
        validate(current);byte[] raw=current.clone();long flags=word(raw,55);
        word(raw,55,(flags&2)|(active?1:0));word(raw,60,checksum(raw));validate(raw);return raw;
    }

    public boolean isActive(byte[] current){validate(current);return(word(current,55)&1)!=0;}

    public void validate(byte[] raw){
        if(raw.length!=PAGE_BYTES||!Arrays.equals(raw,MUTABLE_END,PAGE_BYTES,
                immutableTemplate,MUTABLE_END,PAGE_BYTES))throw new IllegalArgumentException("CIMG immutable tail");
        if(word(raw,0)!=MAGIC||word(raw,5)!=ABI||word(raw,10)!=generation24||
                word(raw,15)>=programs||word(raw,20)==0||word(raw,25)<176||word(raw,25)>8192||
                word(raw,30)<201||word(raw,30)>8192||word(raw,35)>=word(raw,25)||
                word(raw,40)>=word(raw,30)||word(raw,45)!=1||word(raw,50)!=SLOT_COUNT||
                word(raw,55)>3||word(raw,60)!=checksum(raw))throw new IllegalArgumentException("CIMG raw header/checksum");
        for(int i=0;i<SLOT_COUNT;i++){
            word(raw,111+i*6);
            if(symbol(raw,111+i*6+5)>1)throw new IllegalArgumentException("Source raw component mode");
        }
    }
}
