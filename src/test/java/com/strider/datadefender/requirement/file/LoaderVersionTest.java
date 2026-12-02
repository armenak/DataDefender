/*
 * Copyright 2014, Armenak Grigoryan, and individual contributors as indicated
 * by the @authors tag. See the copyright.txt in the distribution for a
 * full listing of individual contributors.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 */
package com.strider.datadefender.requirement.file;

import com.strider.datadefender.requirement.Requirement;

import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.UnmarshalException;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests choosing a schema from a requirement file's anonymizer-version.
 *
 * @author Zaahid Bateson
 */
public class LoaderVersionTest {

    private Requirement load(final String name) throws Exception {
        return new Loader().load(getClass().getResource(name).getFile());
    }

    @Test
    public void testLoadsVersion2() throws Exception {
        final Requirement req = load("v2.xml");
        assertEquals(2.0d, req.getAnonymizerVersion());
        assertEquals(1, req.getTables().size());
    }

    @Test
    public void testMatchesVersionNumerically() throws Exception {
        final Requirement req = load("version-numeric.xml");
        assertEquals(2.0d, req.getAnonymizerVersion());
    }

    @Test
    public void testRejectsUnsupportedVersion() {
        final UnmarshalException ex = assertThrows(
            UnmarshalException.class,
            () -> load("version-unsupported.xml")
        );
        assertTrue(ex.getMessage().contains("9.0"), ex.getMessage());
    }

    @Test
    public void testMissingVersionFailsValidation() {
        assertThrows(JAXBException.class, () -> load("version-missing.xml"));
    }

    @Test
    public void testGetSupportedVersion() throws Exception {
        assertEquals("2.0", Loader.getSupportedVersion("2.0"));
        assertEquals("2.0", Loader.getSupportedVersion("2.00"));
        assertThrows(UnmarshalException.class, () -> Loader.getSupportedVersion("abc"));
    }
}
