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
package com.strider.datadefender.anonymizer;

import com.strider.datadefender.database.DatabaseException;
import com.strider.datadefender.database.IDbFactory;
import com.strider.datadefender.database.metadata.MetaData;
import com.strider.datadefender.database.metadata.SqlTypeToClass;
import com.strider.datadefender.requirement.Anonymize;
import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.file.Loader;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Runs columns with unique="true" against an in-memory H2 database.
 *
 * @author Zaahid Bateson
 */
@ExtendWith(MockitoExtension.class)
public class DatabaseAnonymizerUniqueTest {

    private static final String URL = "jdbc:h2:mem:unique-test";

    @Mock
    private IDbFactory dbFactory;

    private Connection readConnection;
    private Connection updateConnection;
    private Requirement requirement;

    @BeforeEach
    public void setUp() throws Exception {
        updateConnection = DriverManager.getConnection(URL);
        updateConnection.setAutoCommit(false);
        readConnection = DriverManager.getConnection(URL);
        try (Statement stmt = updateConnection.createStatement()) {
            stmt.execute("CREATE TABLE people (id INT PRIMARY KEY, username VARCHAR(3) UNIQUE)");
            stmt.execute("INSERT INTO people VALUES (1, 'a'), (2, 'b'), (3, 'abc')");
        }
        updateConnection.commit();

        when(dbFactory.getConnection()).thenReturn(readConnection);
        when(dbFactory.getUpdateConnection()).thenReturn(updateConnection);
        when(dbFactory.getVendorName()).thenReturn("h2");
        doReturn(new MetaData(null, readConnection, new SqlTypeToClass())).when(dbFactory).fetchMetaData();

        requirement = new Loader().load(getClass().getResource("unique-column.xml").getFile());
    }

    @AfterEach
    public void tearDown() throws Exception {
        try (Statement stmt = updateConnection.createStatement()) {
            stmt.execute("DROP TABLE people");
        }
        updateConnection.commit();
        readConnection.close();
        updateConnection.close();
    }

    private void run() throws Exception {
        new DatabaseAnonymizer(dbFactory, null, 100, requirement, null).anonymize();
    }

    private List<String> usernames() throws Exception {
        final List<String> names = new ArrayList<>();
        try (Statement stmt = readConnection.createStatement();
            ResultSet rs = stmt.executeQuery("SELECT username FROM people ORDER BY id")) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }

    @Test
    public void testSkipsExistingAndUsedValues() throws Exception {
        // 'b' and 'abc' are current values, 'B ' differs from 'b' only by
        // case and a trailing space, 'abcd' truncates to 'abc', and the
        // second 'x' repeats the first row's new value
        UniqueTestValues.set(List.of("b", "B ", "abcd", "x", "x", "y", "z"));

        run();

        final List<String> names = usernames();
        names.sort(null);
        assertEquals(List.of("x", "y", "z"), names);
    }

    @Test
    public void testWithoutUniqueConflicts() throws Exception {
        requirement.getTables().get(0).getOperations(Anonymize.class).get(0)
            .getColumns().get(0).setUnique(false);
        UniqueTestValues.set(List.of("b", "c", "d"));

        assertThrows(DatabaseException.class, this::run);
    }

    @Test
    public void testFailsWhenPlanRunsOutOfValues() throws Exception {
        UniqueTestValues.set(List.of("q"));

        final DatabaseException ex = assertThrows(DatabaseException.class, this::run);

        final String message = ExceptionUtils.getRootCauseMessage(ex) + " " + ExceptionUtils.getMessage(ex)
            + " " + ExceptionUtils.getStackTrace(ex);
        assertTrue(message.contains("no unused value in " + DatabaseAnonymizer.MAX_UNIQUE_ATTEMPTS), message);
    }
}
