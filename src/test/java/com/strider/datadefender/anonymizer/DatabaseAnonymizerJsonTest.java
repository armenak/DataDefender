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
import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.file.Loader;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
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
 * Tests anonymizing values inside a column's JSON.
 *
 * @author Zaahid Bateson
 */
@ExtendWith(MockitoExtension.class)
public class DatabaseAnonymizerJsonTest {

    private static final String URL = "jdbc:h2:mem:json-test";

    private static final String FORM = "{\"studentId\":1001,\"name\":\"Ann\",\"active\":true,"
        + "\"essay\":\"hello world\",\"empty\":\"\","
        + "\"contacts\":[{\"email\":\"a@x.com\"},{\"email\":\"b@x.com\"}],"
        + "\"nested\":{\"essay\":\"deep text\",\"score\":9.50},"
        + "\"address\":{\"city\":\"Van\"}}";

    private static final String ANONYMIZED = "{\"studentId\":12345678,\"name\":\"Ann\",\"active\":false,"
        + "\"essay\":\"dlrow olleh\",\"empty\":\"\","
        + "\"contacts\":[{\"email\":\"x@example.com\"},{\"email\":\"x@example.com\"}],"
        + "\"nested\":{\"essay\":\"txet peed\",\"score\":9.50},"
        + "\"address\":{\"city\":\"Van\"}}";

    @Mock
    private IDbFactory dbFactory;

    private Requirement requirement;
    private Column column;

    @BeforeEach
    public void setUp() throws Exception {
        requirement = new Loader().load(getClass().getResource("json-column.xml").getFile());
        column = requirement.getTables().get(0).getOperations(Anonymize.class).get(0).getColumns().get(0);
    }

    @Test
    public void testAnonymizesSelectedValues() throws Exception {
        assertTrue(column.isJson());
        assertEquals(ANONYMIZED, column.getNewJsonValue(FORM));
        assertEquals(0, column.getInvalidJsonCount());
    }

    @Test
    public void testLeavesInvalidJsonUnchanged() throws Exception {
        assertEquals("not json {", column.getNewJsonValue("not json {"));
        assertEquals(1, column.getInvalidJsonCount());
    }

    @Test
    public void testAnonymizesTableColumn() throws Exception {
        try (Connection updateConnection = DriverManager.getConnection(URL);
            Connection readConnection = DriverManager.getConnection(URL)) {

            updateConnection.setAutoCommit(false);
            try (Statement stmt = updateConnection.createStatement()) {
                stmt.execute("CREATE TABLE forms (id INT PRIMARY KEY, data VARCHAR(1000))");
            }
            try (PreparedStatement stmt = updateConnection.prepareStatement("INSERT INTO forms VALUES (?, ?)")) {
                stmt.setInt(1, 1);
                stmt.setString(2, FORM);
                stmt.addBatch();
                stmt.setInt(1, 2);
                stmt.setString(2, "plain text");
                stmt.addBatch();
                stmt.executeBatch();
            }
            updateConnection.commit();

            when(dbFactory.getConnection()).thenReturn(readConnection);
            when(dbFactory.getUpdateConnection()).thenReturn(updateConnection);
            when(dbFactory.getVendorName()).thenReturn("H2");
            doReturn(new MetaData(null, readConnection, new SqlTypeToClass())).when(dbFactory).fetchMetaData();

            new DatabaseAnonymizer(dbFactory, null, 100, requirement, null).anonymize();

            final List<String> values = new ArrayList<>();
            try (Statement stmt = readConnection.createStatement();
                ResultSet rs = stmt.executeQuery("SELECT data FROM forms ORDER BY id")) {
                while (rs.next()) {
                    values.add(rs.getString(1));
                }
            }
            assertEquals(List.of(ANONYMIZED, "plain text"), values);
            assertEquals(1, column.getInvalidJsonCount());

            try (Statement stmt = updateConnection.createStatement()) {
                stmt.execute("DROP TABLE forms");
            }
            updateConnection.commit();
        }
    }
}
