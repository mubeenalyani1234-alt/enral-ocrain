package com.enralocrain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeModelPolicyTest {
    @Test fun allowsFreeModelSuffix() {
        assertTrue(FreeModelPolicy.isAllowed("vendor/model:free"))
    }

    @Test fun blocksPaidModelIds() {
        assertFalse(FreeModelPolicy.isAllowed("vendor/model"))
        assertFalse(FreeModelPolicy.isAllowed("vendor/model:paid"))
    }

    @Test fun blocksBlankAndMalformedIds() {
        assertFalse(FreeModelPolicy.isAllowed(""))
        assertFalse(FreeModelPolicy.isAllowed(" "))
        assertFalse(FreeModelPolicy.isAllowed("vendor/model :free"))
        assertFalse(FreeModelPolicy.isAllowed("vendor/model:free\n"))
        assertFalse(FreeModelPolicy.isAllowed("vendor/model/extra:free"))
        assertFalse(FreeModelPolicy.isAllowed("../model:free"))
        assertFalse(FreeModelPolicy.isAllowed("./model:free"))
        assertFalse(FreeModelPolicy.isAllowed("vendor/..:free"))
        assertFalse(FreeModelPolicy.isAllowed("vendor/.:free"))
        assertFalse(FreeModelPolicy.isAllowed("vendor//model:free"))
        assertFalse(FreeModelPolicy.isAllowed("vendor/:free"))
    }

    @Test fun rejectsUnexpectedCharactersAndUppercaseSuffix() {
        assertFalse(FreeModelPolicy.isAllowed("vendor/model:FREE"))
        assertFalse(FreeModelPolicy.isAllowed("vendor/model?query:free"))
        assertFalse(FreeModelPolicy.isAllowed("vendor/model:free/extra"))
    }

    @Test fun filterRemovesPaidModelsAndDuplicates() {
        assertEquals(
            listOf("a/model:free", "b/model:free"),
            FreeModelPolicy.filter(listOf("a/model:free", "paid/model", "a/model:free", "b/model:free"))
        )
    }
    @Test fun filterRejectsTraversalAndNonFreeEntries() {
        assertEquals(
            listOf("safe/model:free"),
            FreeModelPolicy.filter(listOf(
                "safe/model:free",
                "../model:free",
                "vendor/..:free",
                "paid/model:paid",
                "vendor/model"
            ))
        )
    }

}
