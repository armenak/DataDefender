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

import com.strider.datadefender.database.metadata.TableMetaData;
import com.strider.datadefender.requirement.Anonymize;
import com.strider.datadefender.requirement.Column;
import com.strider.datadefender.requirement.Exclude;
import com.strider.datadefender.requirement.Include;
import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.Table;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

import jakarta.xml.bind.JAXBException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests that 2.0 and 3.0 requirement files load into the same model.
 *
 * @author Zaahid Bateson
 */
public class LoaderFormatTest {

    private Requirement load(final String name) throws Exception {
        return new Loader().load(getClass().getResource(name).getFile());
    }

    @Test
    public void testVersion2ColumnsBecomeAnonymize() throws Exception {
        final Table table = load("v2.xml").getTables().get(0);
        assertEquals(1, table.getOperations().size());

        final Anonymize anonymize = (Anonymize) table.getOperations().get(0);
        assertEquals("username != 'admin'", anonymize.getWhere());
        assertEquals("root", anonymize.getExclusions().get(0).getIn());
        assertNull(anonymize.getInclusions());
        assertEquals("username", anonymize.getColumns().get(0).getName());
    }

    @Test
    public void testVersion2NotAttributesBecomeInclusions() throws Exception {
        final Anonymize anonymize = load("v2-inclusions.xml").getTables().get(0)
            .getOperations(Anonymize.class).get(0);

        final List<Exclude> exclusions = anonymize.getExclusions();
        assertEquals(2, exclusions.size());
        assertEquals("x@example.com", exclusions.get(1).getEquals());

        final List<Include> inclusions = anonymize.getInclusions();
        assertEquals(2, inclusions.size());
        assertEquals("status", inclusions.get(0).getName());
        assertEquals("inactive", inclusions.get(0).getEquals());
        assertEquals("email", inclusions.get(1).getName());
        assertEquals("%@example.com", inclusions.get(1).getLike());

        final Column column = anonymize.getColumns().get(0);
        assertEquals(1, column.getInclusions().size());
        final Include columnInclude = column.getInclusions().get(0);
        assertNull(columnInclude.getName());
        assertEquals(List.of("a", "b"), columnInclude.getInList());
    }

    @Test
    public void testVersion3Inclusions() throws Exception {
        final Anonymize anonymize = load("v3-inclusions.xml").getTables().get(0)
            .getOperations(Anonymize.class).get(0);

        assertEquals("status", anonymize.getInclusions().get(0).getName());
        assertTrue(anonymize.getInclusions().get(0).isMatchNull());
        final Column column = anonymize.getColumns().get(0);
        assertEquals("%@example.com", column.getInclusions().get(0).getLike());
    }

    @Test
    public void testConstantColumnValues() throws Exception {
        final List<Column> columns = load("constant-values.xml").getTables().get(0)
            .getOperations(Anonymize.class).get(0).getColumns();

        assertTrue(columns.get(0).isConstant());
        assertNull(columns.get(0).getResolvedPlan());
        assertEquals("changed", columns.get(0).getConstantValue());
        assertEquals(18, columns.get(1).getConstantValue());
        assertNull(columns.get(2).getConstantValue());
    }

    @Test
    public void testRejectsInvalidJsonPath() {
        assertThrows(JAXBException.class, () -> load("json-invalid-path.xml"));
    }

    @Test
    public void testRejectsUniqueConstant() {
        assertThrows(JAXBException.class, () -> load("unique-constant.xml"));
    }

    @Test
    public void testRejectsNullConstantWithContent() {
        assertThrows(JAXBException.class, () -> load("constant-null-with-content.xml"));
    }

    @Test
    public void testVersion3RejectsNotAttributes() {
        assertThrows(JAXBException.class, () -> load("v3-not-equals.xml"));
    }

    @Test
    public void testVersion3KeepsAnonymizeOrder() throws Exception {
        final Requirement req = load("v3.xml");
        assertEquals(3.0d, req.getAnonymizerVersion());

        final List<Anonymize> ops = req.getTables().get(0).getOperations(Anonymize.class);
        assertEquals(2, ops.size());
        assertEquals("username != 'admin'", ops.get(0).getWhere());
        assertEquals("username", ops.get(0).getColumns().get(0).getName());
        assertNull(ops.get(1).getWhere());
        assertEquals("notes", ops.get(1).getColumns().get(0).getName());
        assertNotNull(ops.get(1).getColumns().get(0).getResolvedPlan());
    }

    @Test
    public void testVersion3RejectsBareColumns() {
        assertThrows(JAXBException.class, () -> load("v3-bare-columns.xml"));
    }

    @Test
    public void testVersion2RejectsAnonymize() {
        assertThrows(JAXBException.class, () -> load("v2-anonymize.xml"));
    }

    @Test
    public void testGeneratorWritesVersion3(@TempDir final Path dir) throws Exception {
        final TableMetaData meta = new TableMetaData(null, "users");
        meta.addColumn(1, "id", Integer.class, 10, true, null);
        meta.addColumn(2, "email", String.class, 50, false, null);

        final File out = dir.resolve("generated.xml").toFile();
        Generator.write(Generator.create(List.of(meta.getColumn("email"))), out);

        final Requirement req = new Loader().load(out.getPath());
        assertEquals(3.0d, req.getAnonymizerVersion());
        final Table table = req.getTables().get(0);
        assertEquals("id", table.getPrimaryKey());
        final Anonymize anonymize = table.getOperations(Anonymize.class).get(0);
        assertEquals("email", anonymize.getColumns().get(0).getName());
    }
}
