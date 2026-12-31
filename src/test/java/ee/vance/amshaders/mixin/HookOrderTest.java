package ee.vance.amshaders.mixin;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class HookOrderTest {
    /** Antimatter gathers name tags between its two hooks in the same method, both at the usual 1000. Who leaves the method out has to come first. */
    @Test
    void nameTagsAreLeftOutBeforeTheyAreGathered() throws IOException {
        assertTrue(priority("ee/vance/amshaders/mixin/EntityRendererShadowMixin") < 1000);
    }

    /** Antimatter says at the same place that nobody sees a sprite. Its pixels are only looked at when it does not. */
    @Test
    void unseenSpritesAreHeldBeforeTheirPixelsAreCompared() throws IOException {
        assertTrue(priority("ee/vance/amshaders/mixin/AtlasBlendMixin") > priority("ee/vance/antimatter/mixin/animtex/InterpolationDataAnimMixin"));
    }

    private static int priority(String name) throws IOException {
        ClassNode c = new ClassNode();
        try (var in = HookOrderTest.class.getResourceAsStream("/" + name + ".class")) {
            assertNotNull(in, name);
            new ClassReader(in).accept(c, ClassReader.SKIP_CODE);
        }
        AnnotationNode mixin = c.invisibleAnnotations.stream().filter(a -> a.desc.endsWith("/Mixin;")).findFirst().orElseThrow();
        int at = mixin.values.indexOf("priority");
        return at < 0 ? 1000 : (int) mixin.values.get(at + 1);
    }
}
