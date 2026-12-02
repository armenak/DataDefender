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
import com.strider.datadefender.requirement.Exclude;
import com.strider.datadefender.requirement.Include;
import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.Table;
import com.strider.datadefender.requirement.TableOperation;
import com.strider.datadefender.requirement.Truncate;

import java.sql.Connection;
import java.sql.DriverManager;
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
 * Runs &lt;delete&gt; operations against an in-memory H2 database.
 *
 * @author Zaahid Bateson
 */
@ExtendWith(MockitoExtension.class)
public class DatabaseAnonymizerDeleteTest {

    @Mock
    private IDbFactory dbFactory;

    private Connection connection;

    @BeforeEach
    public void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:delete-test");
        connection.setAutoCommit(false);
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("CREATE TABLE users (id INT PRIMARY KEY, username VARCHAR(50), status VARCHAR(20))");
            stmt.execute("INSERT INTO users VALUES "
                + "(1, 'admin', 'inactive'), (2, 'alice', 'inactive'), "
                + "(3, 'bob', 'active'), (4, 'carol', NULL), (5, 'root', 'inactive')");
        }
        connection.commit();
    }

    @AfterEach
    public void tearDown() throws Exception {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("DROP TABLE users");
        }
        connection.commit();
        connection.close();
    }

    private void run(final TableOperation... operations) throws Exception {
        final Table table = new Table("users");
        table.getOperations().addAll(List.of(operations));
        final Requirement requirement = new Requirement();
        requirement.setTables(List.of(table));
        new DatabaseAnonymizer(dbFactory, null, 100, requirement, null).anonymize();
    }

    private List<String> remainingUsernames() throws Exception {
        final List<String> names = new ArrayList<>();
        try (Statement stmt = connection.createStatement();
            ResultSet rs = stmt.executeQuery("SELECT username FROM users ORDER BY id")) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }

    private static Exclude exclude(final String name) {
        final Exclude exc = new Exclude();
        exc.setName(name);
        return exc;
    }

    @Test
    public void testDeleteWithWhereAndExclusions() throws Exception {
        when(dbFactory.getUpdateConnection()).thenReturn(connection);
        final Exclude exc = exclude("username");
        exc.setIn("admin,root");
        final Delete delete = new Delete();
        delete.setWhere("status = 'inactive'");
        delete.setExclusions(List.of(exc));

        run(delete);

        assertEquals(List.of("admin", "bob", "carol", "root"), remainingUsernames());
        verify(dbFactory, never()).getConnection();
    }

    @Test
    public void testExclusionsOnlyKeepsMatchingRows() throws Exception {
        when(dbFactory.getUpdateConnection()).thenReturn(connection);
        final Exclude exc = exclude("status");
        exc.setEquals("active");
        final Delete delete = new Delete();
        delete.setExclusions(List.of(exc));

        run(delete);

        assertEquals(List.of("bob"), remainingUsernames());
    }

    @Test
    public void testInclusionsWithExclusions() throws Exception {
        when(dbFactory.getUpdateConnection()).thenReturn(connection);
        final Include inactive = new Include();
        inactive.setName("status");
        inactive.setEquals("inactive");
        final Include nullStatus = new Include();
        nullStatus.setName("status");
        nullStatus.setMatchNull(true);
        final Exclude admin = exclude("username");
        admin.setEquals("admin");
        final Delete delete = new Delete();
        delete.setInclusions(List.of(inactive, nullStatus));
        delete.setExclusions(List.of(admin));

        run(delete);

        assertEquals(List.of("admin", "bob"), remainingUsernames());
    }

    @Test
    public void testMultipleDeletesRunInOrder() throws Exception {
        when(dbFactory.getUpdateConnection()).thenReturn(connection);
        final Delete first = new Delete();
        first.setWhere("username = 'alice'");
        final Delete second = new Delete();
        second.setWhere("status IS NULL");

        run(first, second);

        assertEquals(List.of("admin", "bob", "root"), remainingUsernames());
    }

    @Test
    public void testDeleteAll() throws Exception {
        when(dbFactory.getUpdateConnection()).thenReturn(connection);
        final Delete delete = new Delete();
        delete.setAll(true);

        run(delete);

        assertEquals(List.of(), remainingUsernames());
    }

    @Test
    public void testTruncate() throws Exception {
        when(dbFactory.getUpdateConnection()).thenReturn(connection);

        run(new Truncate());

        assertEquals(List.of(), remainingUsernames());
    }

    @Test
    public void testRefusesUnconditionalDeleteWithoutAll() throws Exception {
        final Delete delete = new Delete();
        delete.setExclusions(List.of(exclude("username")));

        assertThrows(DatabaseException.class, () -> run(delete));
        assertEquals(5, remainingUsernames().size());
    }
}
