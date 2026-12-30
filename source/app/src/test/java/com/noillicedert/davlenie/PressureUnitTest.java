package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PressureUnitTest {
    @Test
    public void defaultForMissingPreferenceIsMillimetres() {
        assertEquals(PressureUnit.MMHG, PressureUnit.fromKey(null));
        assertEquals(PressureUnit.MMHG, PressureUnit.fromKey("unknown"));
    }

    @Test
    public void keysSelectUnits() {
        assertEquals(PressureUnit.MMHG, PressureUnit.fromKey("mmhg"));
        assertEquals(PressureUnit.HPA, PressureUnit.fromKey("hpa"));
    }

    @Test
    public void normalAtmosphereInMillimetres() {
        // 1013,25 гПа — привычные 760 мм рт. ст.
        assertEquals(760.0, PressureUnit.MMHG.fromHpa(1013.25), 0.01);
    }

    @Test
    public void standardFourHectopascalThresholdBecomesThreeMillimetres() {
        assertEquals(3.0002, PressureUnit.MMHG.fromHpa(4.0), 0.001);
        assertEquals(2.2502, PressureUnit.MMHG.fromHpa(3.0), 0.001);
        assertEquals(4.5004, PressureUnit.MMHG.fromHpa(6.0), 0.001);
    }

    @Test
    public void hectopascalsAreUnchanged() {
        assertEquals(1013.25, PressureUnit.HPA.fromHpa(1013.25), 0.0);
        assertEquals(4.4, PressureUnit.HPA.fromHpa(4.4), 0.0);
    }

    @Test
    public void conversionRoundTrips() {
        for (PressureUnit unit : PressureUnit.values()) {
            double original = 1025.5;
            assertEquals(original, unit.toHpa(unit.fromHpa(original)), 0.000001);
        }
    }

    @Test
    public void signDecisionUsesUnitsActuallyShown() {
        // 0,06 гПа при переводе в мм рт. ст. — это 0,045, то есть на экране
        // «0,0». Нельзя писать «Минус 0,0 мм рт. ст.».
        assertEquals(true, PressureUnit.MMHG.roundsToZeroTenths(-0.06));
        assertEquals(false, PressureUnit.MMHG.roundsToZeroTenths(-0.07));
        // Те же 0,06 гПа в гектопаскалях видны как 0,1 и имеют знак.
        assertEquals(false, PressureUnit.HPA.roundsToZeroTenths(-0.06));
        assertEquals(true, PressureUnit.HPA.roundsToZeroTenths(0.04));
        assertEquals(false, PressureUnit.MMHG.roundsToZeroTenths(0.07));
    }
}
