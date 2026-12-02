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
import com.strider.datadefender.requirement.Column;
import com.strider.datadefender.requirement.Execute;
import com.strider.datadefender.requirement.Insert;
import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.RequirementException;
import com.strider.datadefender.requirement.RequirementStep;
import com.strider.datadefender.requirement.Table;
import com.strider.datadefender.requirement.TableOperation;
import com.strider.datadefender.requirement.Truncate;

import java.util.List;
import java.util.stream.Collectors;

import jakarta.xml.bind.JAXBException;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the enabled and disabled attributes and Requirement#applySwitches.
 *
 * @author Zaahid Bateson
 */
public class LoaderSwitchesTest {

    private Requirement load(final String name) throws Exception {
        return new Loader().load(getClass().getResource(name).getFile());
    }

    private Requirement apply(final List<String> enable, final List<String> disable) throws Exception {
        final Requirement requirement = load("switches.xml");
        requirement.applySwitches(enable, disable);
        return requirement;
    }

    private static List<String> describe(final List<RequirementStep> steps) {
        return steps.stream().map((step) -> {
            if (step instanceof Table table) {
                return table.getName();
            }
            return ((Execute) step).getSql();
        }).collect(Collectors.toList());
    }

    private static List<String> describe(final Table table) {
        return table.getOperations().stream().map(LoaderSwitchesTest::describe).collect(Collectors.toList());
    }

    private static String describe(final TableOperation operation) {
        if (operation instanceof Anonymize anonymize) {
            return "anonymize " + anonymize.getColumns().stream()
                .map(Column::getName)
                .collect(Collectors.joining(","));
        } else if (operation instanceof Execute execute) {
            return execute.getSql();
        } else if (operation instanceof Insert) {
            return "insert";
        } else if (operation instanceof Truncate) {
            return "truncate";
        }
        return "delete";
    }

    @Test
    public void testLoadsNames() throws Exception {
        final Column column = load("switches.xml").getTables().get(0)
            .getOperations(Anonymize.class).get(0).getColumns().get(1);
        assertEquals(List.of("student-id", "all-ids"), column.getEnabled());
        assertEquals(List.of("student-id", "all-ids"), column.getEnableNames());
    }

    @Test
    public void testNoNamesPassed() throws Exception {
        final Requirement requirement = apply(List.of(), List.of());
        assertEquals(List.of("SELECT 1", "users"), describe(requirement.getSteps()));
        assertEquals(
            List.of("anonymize username,email", "anonymize phone", "DELETE FROM users_tmp"),
            describe(requirement.getTables().get(0))
        );
    }

    @Test
    public void testEnableAndDisable() throws Exception {
        final Requirement requirement = apply(List.of("student-id"), List.of("keep-emails"));
        assertEquals(List.of("SELECT 1", "users", "submissions"), describe(requirement.getSteps()));
        assertEquals(
            List.of("anonymize username,student_id", "anonymize notes", "DELETE FROM users_tmp"),
            describe(requirement.getTables().get(0))
        );
    }

    @Test
    public void testAnyEnabledNameMatches() throws Exception {
        final Requirement requirement = apply(List.of("all-ids"), List.of());
        assertEquals(List.of("SELECT 1", "users"), describe(requirement.getSteps()));
        assertEquals(
            List.of("anonymize username,student_id,email", "anonymize phone", "DELETE FROM users_tmp"),
            describe(requirement.getTables().get(0))
        );
    }

    @Test
    public void testOperationsAndExecutes() throws Exception {
        final Requirement requirement = apply(List.of("reset", "test-accounts"), List.of("no-cleanup"));
        assertEquals(List.of("DELETE FROM audit_log", "SELECT 1", "users"), describe(requirement.getSteps()));
        assertEquals(
            List.of("truncate", "anonymize username,email", "anonymize phone", "insert"),
            describe(requirement.getTables().get(0))
        );
    }

    @Test
    public void testRejectsUnknownEnableName() {
        final RequirementException ex = assertThrows(
            RequirementException.class,
            () -> apply(List.of("student-idd"), List.of())
        );
        assertEquals(
            "--enable student-idd doesn't match a name in any enabled attribute of the requirement file"
            + " (names used: all-ids, reset, student-id, test-accounts)",
            ex.getMessage()
        );
    }

    @Test
    public void testRejectsUnknownDisableName() {
        final RequirementException ex = assertThrows(
            RequirementException.class,
            () -> apply(List.of(), List.of("student-id"))
        );
        assertEquals(
            "--disable student-id doesn't match a name in any disabled attribute of the requirement file"
            + " (names used: keep-emails, no-cleanup)",
            ex.getMessage()
        );
    }

    @Test
    public void testRejectsBooleanMixedWithNames() {
        assertThrows(JAXBException.class, () -> load("switches-mixed.xml"));
    }

    @Test
    public void testRejectsBooleanDisabled() {
        assertThrows(JAXBException.class, () -> load("switches-disabled-boolean.xml"));
    }

    @Test
    public void testVersion2RejectsSwitches() {
        assertThrows(JAXBException.class, () -> load("v2-switches.xml"));
    }
}
