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

import com.strider.datadefender.requirement.Delete;
import com.strider.datadefender.requirement.Insert;
import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.Table;
import com.strider.datadefender.requirement.TableOperation;

import java.util.List;

import jakarta.xml.bind.JAXBException;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests loading &lt;insert&gt; operations from a requirement file.
 *
 * @author Zaahid Bateson
 */
public class LoaderInsertTest {

    private Requirement load(final String name) throws Exception {
        return new Loader().load(getClass().getResource(name).getFile());
    }

    @Test
    public void testLoadsInsertRows() throws Exception {
        final List<TableOperation> ops = load("insert-valid.xml").getTables().get(0).getOperations();
        assertEquals(2, ops.size());
        assertTrue(ops.get(0) instanceof Delete);

        final Insert insert = (Insert) ops.get(1);
        assertEquals(List.of("username", "notes", "deleted_at", "role_id"), insert.getColumnNames());

        final List<Insert.Value> first = insert.getRows().get(0).getValues();
        assertEquals("test-admin", first.get(0).getLiteralValue());
        assertEquals("", first.get(1).getLiteralValue());
        assertNull(first.get(2).getLiteralValue());

        final List<Insert.Value> second = insert.getRows().get(1).getValues();
        assertEquals(" test-user ", second.get(0).getLiteralValue());
        assertEquals("2", second.get(1).getLiteralValue());
    }

    @Test
    public void testLoadsMatchSettings() throws Exception {
        final Table table = load("insert-match.xml").getTables().get(0);
        final List<Insert> inserts = table.getOperations(Insert.class);

        assertEquals(Insert.IfExists.UPDATE, inserts.get(0).getIfExists());
        assertEquals(List.of("username", "email"), inserts.get(0).getMatchColumns(table));

        assertEquals(Insert.IfExists.SKIP, inserts.get(1).getIfExists());
        assertEquals(List.of("id"), inserts.get(1).getMatchColumns(table));

        assertEquals(Insert.IfExists.ERROR, inserts.get(2).getIfExists());
        assertEquals(List.of(), inserts.get(2).getMatchColumns(table));
    }

    @Test
    public void testRejectsSkipWithoutMatchOrKey() {
        assertThrows(JAXBException.class, () -> load("insert-skip-no-key.xml"));
    }

    @Test
    public void testRejectsRowMissingMatchValue() {
        assertThrows(JAXBException.class, () -> load("insert-missing-match-value.xml"));
    }

    @Test
    public void testRejectsNullWithContent() {
        assertThrows(JAXBException.class, () -> load("insert-null-with-content.xml"));
    }

    @Test
    public void testRejectsDuplicateColumn() {
        assertThrows(JAXBException.class, () -> load("insert-duplicate-column.xml"));
    }
}
