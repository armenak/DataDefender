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

import com.strider.datadefender.requirement.Column;
import com.strider.datadefender.requirement.Exclude;

import java.sql.ResultSet;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Tests the in and not-in attributes of a column's exclusions.
 *
 * @author Zaahid Bateson
 */
@ExtendWith(MockitoExtension.class)
public class DatabaseAnonymizerColumnExclusionTest {

    @Mock
    private ResultSet row;

    private final DatabaseAnonymizer anonymizer = new DatabaseAnonymizer(null, null, 100, null, null);

    private static Column column(final Exclude... exclusions) {
        final Column column = new Column("email");
        column.setExclusions(List.of(exclusions));
        return column;
    }

    @Test
    public void testInExcludesListedValues() throws Exception {
        final Exclude exc = new Exclude();
        exc.setExcludeIn("a@example.com,b@example.com");
        final Column column = column(exc);

        when(row.getString("email")).thenReturn("b@example.com");
        assertTrue(anonymizer.isExcludedColumn(row, column));

        when(row.getString("email")).thenReturn("c@example.com");
        assertFalse(anonymizer.isExcludedColumn(row, column));
    }

    @Test
    public void testInOnAnotherColumn() throws Exception {
        final Exclude exc = new Exclude();
        exc.setName("username");
        exc.setExcludeIn("admin|root");
        exc.setInSeparator("|");
        final Column column = column(exc);

        when(row.getString("email")).thenReturn("a@example.com");
        when(row.getString("username")).thenReturn("root");
        assertTrue(anonymizer.isExcludedColumn(row, column));

        when(row.getString("username")).thenReturn("alice");
        assertFalse(anonymizer.isExcludedColumn(row, column));
    }

    @Test
    public void testNotInExcludesValuesNotListed() throws Exception {
        final Exclude exc = new Exclude();
        exc.setExcludeNotIn("a@example.com,b@example.com");
        final Column column = column(exc);

        when(row.getString("email")).thenReturn("a@example.com");
        assertFalse(anonymizer.isExcludedColumn(row, column));

        when(row.getString("email")).thenReturn("c@example.com");
        assertTrue(anonymizer.isExcludedColumn(row, column));
    }

    @Test
    public void testNotInCombinesWithNotEquals() throws Exception {
        final Exclude notIn = new Exclude();
        notIn.setExcludeNotIn("a@example.com");
        final Exclude notEquals = new Exclude();
        notEquals.setNotEquals("b@example.com");
        final Column column = column(notIn, notEquals);

        when(row.getString("email")).thenReturn("b@example.com");
        assertFalse(anonymizer.isExcludedColumn(row, column));

        when(row.getString("email")).thenReturn("c@example.com");
        assertTrue(anonymizer.isExcludedColumn(row, column));
    }
}
