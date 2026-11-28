package com.argutus.blockades;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * B8.4 FIRST door (1.0.1) - the reflective surface contract.
 * ArgutusFactions' BlockadesHook resolves, on the Blockades plugin
 * class OR its manager(), the FIRST of the names
 * liftBlockadesForWar / liftForWar / closeBlockadesForWar with a
 * (String, String, double) signature (then (String,String), then
 * the UUID variants), and reads a Number result as the lifted
 * count. These tests pin the exact primary signature on BOTH
 * classes so the probe can never silently fall back again.
 */
class LiftApiContractTest {

    private static void assertLiftSignature(Class<?> cls, String name) {
        Method m;
        try {
            m = cls.getMethod(name, String.class, String.class, double.class);
        } catch (NoSuchMethodException e) {
            fail(cls.getSimpleName() + " is missing the probed signature "
                    + name + "(String, String, double): " + e.getMessage());
            return;
        }
        assertTrue(Modifier.isPublic(m.getModifiers()), name + " on " + cls.getSimpleName() + " must be public");
        assertEquals(int.class, m.getReturnType(),
                name + " on " + cls.getSimpleName() + " must return int (the lifted count)");
    }

    @Test void pluginExposesThePrimaryLiftSignature() {
        assertLiftSignature(ArgutusBlockades.class, "liftBlockadesForWar");
    }

    @Test void managerExposesThePrimaryLiftSignature() {
        assertLiftSignature(BlockadesManager.class, "liftBlockadesForWar");
    }

    @Test void bothClassesAlsoExposeTheProbedAlias() {
        assertLiftSignature(ArgutusBlockades.class, "liftForWar");
        assertLiftSignature(BlockadesManager.class, "liftForWar");
    }
}
