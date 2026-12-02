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
package com.strider.datadefender.requirement;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlEnumValue;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * JAXB class for a table's &lt;insert&gt; elements, each inserting the
 * literal rows listed under it.
 *
 * With match columns, each row is first looked up by its values for those
 * columns, and if-exists decides what happens when a row already exists.
 *
 * @author Zaahid Bateson
 */
@XmlAccessorType(XmlAccessType.NONE)
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
public class Insert extends Switchable implements TableOperation {

    @XmlEnum
    public enum IfExists {
        @XmlEnumValue("error")
        ERROR,
        @XmlEnumValue("skip")
        SKIP,
        @XmlEnumValue("update")
        UPDATE
    }

    @XmlAccessorType(XmlAccessType.NONE)
    @Data
    @NoArgsConstructor
    public static class Row {

        @XmlElement(name = "value")
        private List<Value> values = new ArrayList<>();

        public Row(final List<Value> values) {
            this.values = values;
        }

        public List<String> getColumnNames() {
            return values.stream().map(Value::getColumn).collect(Collectors.toList());
        }

        public void validate() throws RequirementException {
            final Set<String> seen = new HashSet<>();
            for (final Value value : values) {
                if (!seen.add(value.getColumn())) {
                    throw new RequirementException(
                        "An <insert> <row> has more than one <value> for column " + value.getColumn()
                    );
                }
            }
        }

        public void afterUnmarshal(final Unmarshaller unmarshaller, final Object parent) throws RequirementException {
            validate();
        }
    }

    @XmlAccessorType(XmlAccessType.NONE)
    @Data
    @EqualsAndHashCode(callSuper = true)
    @NoArgsConstructor
    public static class Value extends Literal {

        @XmlAttribute
        private String column;

        public Value(final String column, final String text) {
            super(text);
            this.column = column;
        }
    }

    /**
     * Comma-separated columns identifying an existing row.
     */
    @XmlAttribute
    private String match;

    @XmlAttribute(name = "if-exists")
    private IfExists ifExists = IfExists.ERROR;

    @XmlElement(name = "row")
    private List<Row> rows = new ArrayList<>();

    public Insert(final List<Row> rows) {
        this.rows = rows;
    }

    /**
     * Returns the distinct column names used across all rows, in the order
     * they first appear.
     *
     * @return
     */
    public List<String> getColumnNames() {
        return rows.stream()
            .flatMap((r) -> r.getColumnNames().stream())
            .distinct()
            .collect(Collectors.toList());
    }

    /**
     * Returns the columns rows are looked up by before inserting: the match
     * attribute's, or the table's primary key if if-exists is skip or update.
     * Empty if rows are inserted without a lookup.
     *
     * @param table
     * @return
     */
    public List<String> getMatchColumns(final Table table) {
        if (StringUtils.isNotBlank(match)) {
            return Arrays.stream(match.split(","))
                .map(String::trim)
                .filter(StringUtils::isNotEmpty)
                .collect(Collectors.toList());
        }
        if (ifExists == IfExists.ERROR) {
            return List.of();
        }
        if (CollectionUtils.isNotEmpty(table.getPrimaryKeys())) {
            return table.getPrimaryKeys();
        }
        if (StringUtils.isNotBlank(table.getPrimaryKey())) {
            return List.of(table.getPrimaryKey());
        }
        return List.of();
    }

    public void validate(final Table table) throws RequirementException {
        final List<String> matchColumns = getMatchColumns(table);
        if (ifExists != IfExists.ERROR && matchColumns.isEmpty()) {
            throw new RequirementException(
                "An <insert> into table " + table.getName() + " with if-exists=\""
                + ifExists.name().toLowerCase(Locale.ROOT) + "\" needs a match attribute or a table primary key"
            );
        }
        for (final Row row : rows) {
            final List<String> columns = row.getColumnNames();
            for (final String matchColumn : matchColumns) {
                if (!columns.contains(matchColumn)) {
                    throw new RequirementException(
                        "An <insert> <row> for table " + table.getName()
                        + " has no <value> for match column " + matchColumn
                    );
                }
            }
        }
    }

    @Override
    public void afterUnmarshal(final Unmarshaller unmarshaller, final Object parent) throws RequirementException {
        super.afterUnmarshal(unmarshaller, parent);
        if (parent instanceof Table) {
            validate((Table) parent);
        }
    }
}
