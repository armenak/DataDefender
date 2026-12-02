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

import com.strider.datadefender.database.IDbFactory;
import com.strider.datadefender.database.metadata.MetaData;
import com.strider.datadefender.database.metadata.SqlTypeToClass;
import com.strider.datadefender.requirement.Anonymize;
import com.strider.datadefender.requirement.Column;
import com.strider.datadefender.requirement.Exclude;
import com.strider.datadefender.requirement.Literal;
import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.Table;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Runs &lt;anonymize&gt; operations with constant column values against an
 * in-memory H2 database.
 *
 * @author Zaahid Bateson
 */
@ExtendWith(MockitoExtension.class)
public class DatabaseAnonymizerConstantTest {

    private static final String URL = "jdbc:h2:mem:constant-test";

    @Mock
    private IDbFactory dbFactory;

    private Connection readConnection;
    private Connection updateConnection;

    @BeforeEach
    public void setUp() throws Exception {
        updateConnection = DriverManager.getConnection(URL);
        updateConnection.setAutoCommit(false);
        readConnection = DriverManager.getConnection(URL);
        try (Statement stmt = updateConnection.createStatement()) {
            stmt.execute("CREATE TABLE people (id INT PRIMARY KEY, name VARCHAR(50), "
                + "password VARCHAR(50), age INT)");
            stmt.execute("INSERT INTO people VALUES "
                + "(1, 'admin', 'secret1', 40), (2, 'alice', 'secret2', 30), "
                + "(3, 'bob', '', 20), (4, 'carol', NULL, NULL)");
        }
        updateConnection.commit();
        when(dbFactory.getUpdateConnection()).thenReturn(updateConnection);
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

    private DatabaseAnonymizer anonymizer(final Anonymize anonymize) {
        final Table table = new Table("people");
        table.setPrimaryKey("id");
        table.getOperations().add(anonymize);
        final Requirement requirement = new Requirement();
        requirement.setTables(List.of(table));
        return new DatabaseAnonymizer(dbFactory, null, 100, requirement, null);
    }

    private static Column constant(final String name, final String text, final boolean skipEmpty) {
        final Column column = new Column(name);
        column.setIgnoreEmpty(skipEmpty);
        final Literal literal = new Literal(text);
        literal.setNullValue(text == null);
        column.setValue(literal);
        return column;
    }

    private List<List<Object>> people() throws Exception {
        final List<List<Object>> rows = new ArrayList<>();
        try (Statement stmt = readConnection.createStatement();
            ResultSet rs = stmt.executeQuery("SELECT name, password, age FROM people ORDER BY id")) {
            while (rs.next()) {
                rows.add(Arrays.asList(rs.getObject(1), rs.getObject(2), rs.getObject(3)));
            }
        }
        return rows;
    }

    @Test
    public void testSetBasedUpdate() throws Exception {
        final Column age = constant("age", "18", false);
        age.setType(Integer.class);
        final Exclude admin = new Exclude();
        admin.setName("name");
        admin.setEquals("admin");
        final Anonymize anonymize = new Anonymize(
            "id < 4",
            List.of(admin),
            null,
            List.of(constant("password", "changed", false), age, constant("name", null, false))
        );
        final DatabaseAnonymizer anonymizer = anonymizer(anonymize);
        assertTrue(anonymizer.isSetBased(anonymize));

        anonymizer.anonymize();

        assertEquals(List.of(
            Arrays.asList("admin", "secret1", 40),
            Arrays.asList(null, "changed", 18),
            Arrays.asList(null, "changed", 18),
            Arrays.asList("carol", null, null)
        ), people());
        verify(dbFactory, never()).getConnection();
    }

    @Test
    public void testSkipEmptyUsesRowUpdates() throws Exception {
        when(dbFactory.getConnection()).thenReturn(readConnection);
        when(dbFactory.getVendorName()).thenReturn("h2");
        final MetaData metaData = new MetaData(null, readConnection, new SqlTypeToClass());
        doReturn(metaData).when(dbFactory).fetchMetaData();

        final Anonymize anonymize = new Anonymize(List.of(constant("password", "changed", true)));
        final DatabaseAnonymizer anonymizer = anonymizer(anonymize);
        assertFalse(anonymizer.isSetBased(anonymize));

        anonymizer.anonymize();

        assertEquals(List.of(
            Arrays.asList("admin", "changed", 40),
            Arrays.asList("alice", "changed", 30),
            Arrays.asList("bob", "", 20),
            Arrays.asList("carol", null, null)
        ), people());
    }
}
