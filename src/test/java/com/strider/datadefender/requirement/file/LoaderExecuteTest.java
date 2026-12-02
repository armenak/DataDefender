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
import com.strider.datadefender.requirement.Execute;
import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.RequirementStep;
import com.strider.datadefender.requirement.Table;
import com.strider.datadefender.requirement.TableOperation;

import java.util.List;

import jakarta.xml.bind.JAXBException;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests loading &lt;execute&gt; elements and filtering steps by table.
 *
 * @author Zaahid Bateson
 */
public class LoaderExecuteTest {

    private Requirement load(final String name) throws Exception {
        return new Loader().load(getClass().getResource(name).getFile());
    }

    @Test
    public void testLoadsStepsInOrder() throws Exception {
        final Requirement req = load("execute-valid.xml");

        final List<RequirementStep> steps = req.getSteps();
        assertEquals(4, steps.size());
        assertEquals("SET FOREIGN_KEY_CHECKS = 0", ((Execute) steps.get(0)).getSql());
        assertEquals("users", ((Table) steps.get(1)).getName());
        assertEquals("orders", ((Table) steps.get(2)).getName());
        assertEquals("SET FOREIGN_KEY_CHECKS = 1", ((Execute) steps.get(3)).getSql());
        assertEquals(2, req.getTables().size());

        final List<TableOperation> ops = req.getTables().get(0).getOperations();
        assertEquals(3, ops.size());
        assertEquals("ALTER TABLE users DISABLE TRIGGER ALL", ((Execute) ops.get(0)).getSql());
        assertTrue(ops.get(1) instanceof Delete);
        assertEquals("ALTER TABLE users ENABLE TRIGGER ALL", ((Execute) ops.get(2)).getSql());
    }

    @Test
    public void testFilterKeepsTopLevelExecutes() throws Exception {
        final List<RequirementStep> steps = load("execute-valid.xml").getFilteredSteps(List.of("orders"));
        assertEquals(3, steps.size());
        assertTrue(steps.get(0) instanceof Execute);
        assertEquals("orders", ((Table) steps.get(1)).getName());
        assertTrue(steps.get(2) instanceof Execute);
    }

    @Test
    public void testRejectsBlankExecute() {
        assertThrows(JAXBException.class, () -> load("execute-blank.xml"));
    }
}
