package org.praxisplatform.uischema.extension;

import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.annotation.PresentationPresenter;
import org.praxisplatform.uischema.annotation.PresentationTone;
import org.praxisplatform.uischema.annotation.UiPresentation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ResolverUtilsTest {

    @Target({ElementType.FIELD, ElementType.ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @UiPresentation(presenter = PresentationPresenter.STATUS, tone = PresentationTone.SUCCESS)
    @interface OneHopStatusStereotype {
    }

    @Target({ElementType.FIELD, ElementType.ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @UiPresentation(presenter = PresentationPresenter.CHIP, tone = PresentationTone.INFO)
    @interface TwoHopChipBase {
    }

    @Target({ElementType.FIELD, ElementType.ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @TwoHopChipBase
    @interface TwoHopWrapperStereotype {
    }

    @Target({ElementType.FIELD, ElementType.ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @CycleB
    @interface CycleA {
    }

    @Target({ElementType.FIELD, ElementType.ANNOTATION_TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @CycleA
    @interface CycleB {
    }

    @OneHopStatusStereotype
    @UiPresentation(presenter = PresentationPresenter.BADGE, tone = PresentationTone.WARNING)
    private String stereotypeDeclaredFirst;

    @UiPresentation(presenter = PresentationPresenter.BADGE, tone = PresentationTone.WARNING)
    @OneHopStatusStereotype
    private String directDeclaredFirst;

    @TwoHopWrapperStereotype
    @OneHopStatusStereotype
    private String deeperDeclaredFirst;

    @TwoHopWrapperStereotype
    @OneHopStatusStereotype
    @UiPresentation(presenter = PresentationPresenter.BADGE, tone = PresentationTone.WARNING)
    private String multiLevelWithDirect;

    @CycleA
    private String cyclicOnly;

    @Test
    void directAnnotationAlwaysWinsOverMetaStereotypeRegardlessOfArrayOrder() throws Exception {
        var first = ResolverUtils.getAnnotation(
                UiPresentation.class,
                ResolverUtilsTest.class.getDeclaredField("stereotypeDeclaredFirst").getAnnotations()
        );
        var second = ResolverUtils.getAnnotation(
                UiPresentation.class,
                ResolverUtilsTest.class.getDeclaredField("directDeclaredFirst").getAnnotations()
        );

        assertNotNull(first);
        assertEquals(PresentationPresenter.BADGE, first.presenter());
        assertEquals(PresentationTone.WARNING, first.tone());

        assertNotNull(second);
        assertEquals(PresentationPresenter.BADGE, second.presenter());
        assertEquals(PresentationTone.WARNING, second.tone());
    }

    @Test
    void nearerMetaAnnotationWinsOverDeeperMetaAnnotationAndCyclesTerminate() throws Exception {
        var resolved = ResolverUtils.getAnnotation(
                UiPresentation.class,
                ResolverUtilsTest.class.getDeclaredField("deeperDeclaredFirst").getAnnotations()
        );
        assertNotNull(resolved);
        assertEquals(PresentationPresenter.STATUS, resolved.presenter());

        var cyclic = ResolverUtils.getAnnotation(
                UiPresentation.class,
                ResolverUtilsTest.class.getDeclaredField("cyclicOnly").getAnnotations()
        );
        assertNull(cyclic);
    }

    @Test
    void precedenceOrderReturnsDeepestStereotypeFirstAndDirectAnnotationLast() throws Exception {
        var ordered = ResolverUtils.getAnnotationsInPrecedenceOrder(
                UiPresentation.class,
                ResolverUtilsTest.class.getDeclaredField("multiLevelWithDirect").getAnnotations()
        );
        assertEquals(3, ordered.size());
        assertEquals(PresentationPresenter.CHIP, ordered.get(0).presenter());
        assertEquals(PresentationPresenter.STATUS, ordered.get(1).presenter());
        assertEquals(PresentationPresenter.BADGE, ordered.get(2).presenter());

        var highest = ResolverUtils.getAnnotation(
                UiPresentation.class,
                ResolverUtilsTest.class.getDeclaredField("multiLevelWithDirect").getAnnotations()
        );
        assertNotNull(highest);
        assertEquals(PresentationPresenter.BADGE, highest.presenter());
    }
}
