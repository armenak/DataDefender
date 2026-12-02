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
import com.strider.datadefender.requirement.Execute;
import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.Table;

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
 * Runs &lt;execute&gt; statements against an in-memory H2 database.
 *
 * @author Zaahid Bateson
 */
@ExtendWith(MockitoExtension.class)
public class DatabaseAnonymizerExecuteTest {

    @Mock
    private IDbFactory dbFactory;

    private Connection connection;

    @BeforeEach
    public void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:execute-test");
        connection.setAutoCommit(false);
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("CREATE TABLE log (id INT AUTO_INCREMENT PRIMARY KEY, entry VARCHAR(50))");
        }
        connection.commit();
        when(dbFactory.getUpdateConnection()).thenReturn(connection);
    }

    @AfterEach
    public void tearDown() throws Exception {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("DROP TABLE log");
        }
        connection.commit();
        connection.close();
    }

    private static Execute log(final String entry) {
        return new Execute("INSERT INTO log (entry) VALUES ('" + entry + "')");
    }

    private List<String> entries() throws Exception {
        final List<String> entries = new ArrayList<>();
        try (Statement stmt = connection.createStatement();
            ResultSet rs = stmt.executeQuery("SELECT entry FROM log ORDER BY id")) {
            while (rs.next()) {
                entries.add(rs.getString(1));
            }
        }
        return entries;
    }

    private Requirement requirement() {
        final Delete deleteSecond = new Delete();
        deleteSecond.setWhere("entry = 'log-second'");

        final Table log = new Table("log");
        log.getOperations().addAll(List.of(
            log("log-first"),
            log("log-second"),
            deleteSecond,
            log("log-third")
        ));
        final Table other = new Table("other");
        other.getOperations().add(new Execute("NOT VALID SQL"));

        final Requirement requirement = new Requirement();
        requirement.getSteps().addAll(List.of(log("setup"), log, other, log("teardown")));
        return requirement;
    }

    @Test
    public void testRunsStepsAndOperationsInOrder() throws Exception {
        final Requirement requirement = requirement();
        requirement.getSteps().remove(2);

        new DatabaseAnonymizer(dbFactory, null, 100, requirement, null).anonymize();

        assertEquals(List.of("setup", "log-first", "log-third", "teardown"), entries());
    }

    @Test
    public void testTableFilterSkipsTableExecutes() throws Exception {
        new DatabaseAnonymizer(dbFactory, null, 100, requirement(), List.of("log")).anonymize();

        assertEquals(List.of("setup", "log-first", "log-third", "teardown"), entries());
    }

    @Test
    public void testFailedStatementThrows() {
        final Requirement requirement = requirement();

        assertThrows(
            DatabaseException.class,
            () -> new DatabaseAnonymizer(dbFactory, null, 100, requirement, null).anonymize()
        );
    }
}
