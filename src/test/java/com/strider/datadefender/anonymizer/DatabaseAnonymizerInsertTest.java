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
import com.strider.datadefender.requirement.Delete;
import com.strider.datadefender.requirement.Insert;
import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.Table;
import com.strider.datadefender.requirement.TableOperation;

import java.sql.Connection;
import java.sql.Date;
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
 * Runs &lt;insert&gt; operations against an in-memory H2 database.
 *
 * @author Zaahid Bateson
 */
@ExtendWith(MockitoExtension.class)
public class DatabaseAnonymizerInsertTest {

    @Mock
    private IDbFactory dbFactory;

    private Connection connection;

    @BeforeEach
    public void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:insert-test");
        connection.setAutoCommit(false);
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("CREATE TABLE accounts (id INT PRIMARY KEY, username VARCHAR(50), "
                + "role_id INT, created DATE, notes VARCHAR(50) DEFAULT 'none')");
            stmt.execute("INSERT INTO accounts (id, username, role_id) VALUES (1, 'existing', 2)");
        }
        connection.commit();
        when(dbFactory.getUpdateConnection()).thenReturn(connection);
    }

    @AfterEach
    public void tearDown() throws Exception {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("DROP TABLE accounts");
        }
        connection.commit();
        connection.close();
    }

    private void run(final TableOperation... operations) throws Exception {
        final Table table = new Table("accounts");
        table.setPrimaryKey("id");
        table.getOperations().addAll(List.of(operations));
        final Requirement requirement = new Requirement();
        requirement.setTables(List.of(table));
        new DatabaseAnonymizer(dbFactory, null, 100, requirement, null).anonymize();
    }

    private static Insert.Value value(final String column, final String text) {
        return new Insert.Value(column, text);
    }

    private static Insert.Value nullValue(final String column) {
        final Insert.Value value = new Insert.Value();
        value.setColumn(column);
        value.setNullValue(true);
        return value;
    }

    private static Insert.Row row(final Insert.Value... values) {
        return new Insert.Row(List.of(values));
    }

    private List<List<Object>> accounts() throws Exception {
        final List<List<Object>> rows = new ArrayList<>();
        try (Statement stmt = connection.createStatement();
            ResultSet rs = stmt.executeQuery(
                "SELECT id, username, role_id, created, notes FROM accounts ORDER BY id")) {
            while (rs.next()) {
                final List<Object> row = new ArrayList<>();
                for (int i = 1; i <= 5; ++i) {
                    row.add(rs.getObject(i));
                }
                rows.add(row);
            }
        }
        return rows;
    }

    @Test
    public void testInsertsTypedValues() throws Exception {
        run(new Insert(List.of(
            row(
                value("id", "2"),
                value("username", "test-admin"),
                value("role_id", "1"),
                value("created", "2024-05-01"),
                value("notes", "")
            ),
            row(value("id", "3"), value("username", "test-user"), nullValue("role_id"))
        )));

        final List<List<Object>> rows = accounts();
        assertEquals(3, rows.size());
        assertEquals(List.of(2, "test-admin", 1, Date.valueOf("2024-05-01"), ""), rows.get(1));
        assertEquals(3, rows.get(2).get(0));
        assertNull(rows.get(2).get(2));
        assertNull(rows.get(2).get(3));
        assertEquals("none", rows.get(2).get(4));
    }

    @Test
    public void testDeleteThenInsertIsRepeatable() throws Exception {
        final Delete delete = new Delete();
        delete.setWhere("username LIKE 'test-%'");
        final Insert insert = new Insert(List.of(row(value("id", "2"), value("username", "test-admin"))));

        run(delete, insert);
        run(delete, insert);

        assertEquals(2, accounts().size());
    }

    private static Insert matching(final String match, final Insert.IfExists ifExists, final Insert.Row... rows) {
        final Insert insert = new Insert(List.of(rows));
        insert.setMatch(match);
        insert.setIfExists(ifExists);
        return insert;
    }

    @Test
    public void testSkipExistingRows() throws Exception {
        final Insert insert = matching("username", Insert.IfExists.SKIP,
            row(value("id", "5"), value("username", "existing"), value("role_id", "9")),
            row(value("id", "2"), value("username", "test-user"), value("role_id", "1"))
        );

        run(insert);
        run(insert);

        final List<List<Object>> rows = accounts();
        assertEquals(2, rows.size());
        assertEquals(List.of(1, "existing", 2), rows.get(0).subList(0, 3));
        assertEquals(List.of(2, "test-user", 1), rows.get(1).subList(0, 3));
    }

    @Test
    public void testUpdateExistingRows() throws Exception {
        final Insert insert = matching("username", Insert.IfExists.UPDATE,
            row(value("username", "existing"), value("role_id", "9"), value("notes", "reset")),
            row(value("id", "2"), value("username", "test-user"), value("role_id", "1"))
        );

        run(insert);
        run(insert);

        final List<List<Object>> rows = accounts();
        assertEquals(2, rows.size());
        assertEquals(Arrays.asList(1, "existing", 9, null, "reset"), rows.get(0));
        assertEquals(List.of(2, "test-user", 1), rows.get(1).subList(0, 3));
    }

    @Test
    public void testMatchedRowWithErrorRollsBack() throws Exception {
        final Insert insert = matching("username", Insert.IfExists.ERROR,
            row(value("id", "2"), value("username", "test-user")),
            row(value("id", "3"), value("username", "existing"))
        );

        final DatabaseException ex = assertThrows(DatabaseException.class, () -> run(insert));

        assertTrue(ex.getMessage().contains("username=existing"), ex.getMessage());
        assertEquals(1, accounts().size());
    }

    @Test
    public void testNullMatchValue() throws Exception {
        final Insert insert = matching("username,created", Insert.IfExists.SKIP,
            row(value("id", "2"), value("username", "existing"), nullValue("created")),
            row(value("id", "3"), value("username", "existing"), value("created", "2024-05-01"))
        );

        run(insert);

        final List<List<Object>> rows = accounts();
        assertEquals(2, rows.size());
        assertEquals(3, rows.get(1).get(0));
    }

    @Test
    public void testMatchDefaultsToPrimaryKey() throws Exception {
        final Insert insert = matching(null, Insert.IfExists.SKIP,
            row(value("id", "1"), value("username", "replaced")),
            row(value("id", "2"), value("username", "test-user"))
        );

        run(insert);

        final List<List<Object>> rows = accounts();
        assertEquals(2, rows.size());
        assertEquals("existing", rows.get(0).get(1));
        assertEquals("test-user", rows.get(1).get(1));
    }

    @Test
    public void testFailedRowRollsBackInsert() throws Exception {
        final Insert insert = new Insert(List.of(
            row(value("id", "2"), value("username", "test-admin")),
            row(value("id", "1"), value("username", "duplicate"))
        ));

        assertThrows(DatabaseException.class, () -> run(insert));
        assertEquals(1, accounts().size());
    }
}
