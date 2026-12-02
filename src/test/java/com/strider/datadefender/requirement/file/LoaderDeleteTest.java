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

import com.strider.datadefender.requirement.Anonymize;
import com.strider.datadefender.requirement.Delete;
import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.Table;
import com.strider.datadefender.requirement.TableOperation;
import com.strider.datadefender.requirement.Truncate;

import java.util.List;

import jakarta.xml.bind.JAXBException;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests loading &lt;delete&gt; operations from a requirement file.
 *
 * @author Zaahid Bateson
 */
public class LoaderDeleteTest {

    private Requirement load(final String name) throws Exception {
        return new Loader().load(getClass().getResource(name).getFile());
    }

    @Test
    public void testLoadsDeletesInOrder() throws Exception {
        final Requirement req = load("delete-valid.xml");
        assertEquals(3, req.getTables().size());

        final Table sessions = req.getTables().get(0);
        assertEquals(1, sessions.getOperations().size());
        assertTrue(((Delete) sessions.getOperations().get(0)).isAll());

        final Table cache = req.getTables().get(1);
        assertEquals(1, cache.getOperations().size());
        assertTrue(cache.getOperations().get(0) instanceof Truncate);

        final List<TableOperation> ops = req.getTables().get(2).getOperations();
        assertEquals(3, ops.size());

        final Delete first = (Delete) ops.get(0);
        assertFalse(first.isAll());
        assertEquals("last_login < '2020-01-01'", first.getWhere());
        assertEquals("username", first.getExclusions().get(0).getName());

        final Anonymize anonymize = (Anonymize) ops.get(1);
        assertEquals("username != 'admin'", anonymize.getWhere());

        final Delete last = (Delete) ops.get(2);
        assertNull(last.getWhere());
        assertEquals("active", last.getExclusions().get(0).getEquals());
    }

    @Test
    public void testRejectsDeleteWithoutConditions() {
        assertThrows(JAXBException.class, () -> load("delete-empty.xml"));
    }

    @Test
    public void testRejectsAllCombinedWithWhere() {
        assertThrows(JAXBException.class, () -> load("delete-all-with-where.xml"));
    }
}
