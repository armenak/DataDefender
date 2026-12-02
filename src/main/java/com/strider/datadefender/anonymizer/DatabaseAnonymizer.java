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

import com.strider.datadefender.DataDefenderException;
import com.strider.datadefender.DbConfig;
import com.strider.datadefender.database.DatabaseException;
import com.strider.datadefender.database.IDbFactory;
import com.strider.datadefender.database.metadata.TableMetaData;
import com.strider.datadefender.database.metadata.TableMetaData.ColumnMetaData;
import com.strider.datadefender.requirement.Anonymize;
import com.strider.datadefender.requirement.Column;
import com.strider.datadefender.requirement.Delete;
import com.strider.datadefender.requirement.Exclude;
import com.strider.datadefender.requirement.Execute;
import com.strider.datadefender.requirement.Include;
import com.strider.datadefender.requirement.Insert;
import com.strider.datadefender.requirement.Match;
import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.RequirementStep;
import com.strider.datadefender.requirement.Table;
import com.strider.datadefender.requirement.TableOperation;
import com.strider.datadefender.requirement.Truncate;

import java.lang.reflect.InvocationTargetException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.collections4.CollectionUtils;

import lombok.extern.log4j.Log4j2;
import lombok.RequiredArgsConstructor;
import me.tongfei.progressbar.ProgressBar;

/**
 * Entry point for RDBMS data anonymizer
 *
 * @author Armenak Grigoryan
 */
@RequiredArgsConstructor
@Log4j2
public class DatabaseAnonymizer implements IAnonymizer {

    /**
     * Plan calls allowed per row before a unique column fails, so a plan
     * producing too few distinct values errors out instead of looping.
     */
    static final int MAX_UNIQUE_ATTEMPTS = 100;

    final IDbFactory dbFactory;
    final DbConfig config;
    final int batchSize;
    final Requirement requirement;
    final List<String> tables;

    /**
     * Adds column names from the table to the passed collection of strings.
     *
     * @param table
     * @param sColumns
     */
    private void fillColumnNames(final Anonymize anonymize, final Collection<String> sColumns) {
        for (final Column column : anonymize.getColumns()) {
            sColumns.add(column.getName());
        }
    }

    /**
     * Creates the UPDATE query for a single row of results.
     *
     * @param table
     * @param columns
     * @param keys
     * @param updatableKeys
     * @return the SQL statement
     */
    private String getUpdateQuery(final Table table, final Collection<String> updateColumns, final Collection<String> keys) {
        final StringBuilder sql = new StringBuilder();
        sql.append("UPDATE ").
            append(table.getName()).
            append(" SET ").
            append(StringUtils.join(updateColumns, " = ?, ")).
            append(" = ? WHERE ");

        log.info("keys: " + keys.toString());
        int iteration = 0;
        final int collectionSize = keys.size();
        final StringBuilder whereStmtp = new StringBuilder();
        for (final String key: keys) {
            ++iteration;
            whereStmtp.append(key).append(" = ? ");
            if (collectionSize > iteration) {
                whereStmtp.append(" AND ");
            }
        }
        sql.append(whereStmtp);

        log.debug("getUpdateQuery: " + sql.toString());
        return sql.toString();
    }

    /**
     * Creates the SELECT query for key and update columns.
     *
     * @param tableName
     * @param keys
     * @param columns
     * @return
     */
    private PreparedStatement getSelectQueryStatement(final IDbFactory dbFactory, final Table table, final Anonymize anonymize, final Collection<String> keys, final Collection<String> columns) throws SQLException {

        final List<String> params = new LinkedList<>();
        // final StringBuilder query = new StringBuilder("SELECT DISTINCT ");
        final StringBuilder query = new StringBuilder("SELECT ");
        if (CollectionUtils.isNotEmpty(keys)) {
            query.append(StringUtils.join(keys, ", ")).append(", ");
        }
        query
            .append(StringUtils.join(columns, ", "))
            .append(" FROM ")
            .append(table.getName())
            .append(getWhereClause(anonymize.getWhere(), anonymize.getExclusions(), anonymize.getInclusions(), params));

        final PreparedStatement stmt = dbFactory.getConnection().prepareStatement(
                query.toString(),
                ResultSet.TYPE_FORWARD_ONLY,
                ResultSet.CONCUR_UPDATABLE
        );
        if (dbFactory.getVendorName().equalsIgnoreCase("mysql")) {
            stmt.setFetchSize(Integer.MIN_VALUE);
        }

        int paramIndex = 1;
        for (final String param : params) {
            stmt.setString(paramIndex, param);
            ++paramIndex;
        }

        log.debug("Querying for: " + query.toString());
        if (!params.isEmpty()) {
            log.debug("\t - with parameters: " + StringUtils.join(params, ','));
        }

        return stmt;
    }

    /**
     * Builds a " WHERE (...)" clause from a raw where condition, exclusions
     * and inclusions, adding bound values to params in placeholder order.
     *
     * Each exclusion condition is ANDed, and the inclusion conditions are
     * ORed together as one more ANDed condition.
     *
     * @param where
     * @param exclusions
     * @param inclusions
     * @param params
     * @return the clause, or an empty string if there are no conditions
     */
    private String getWhereClause(
        final String where,
        final List<Exclude> exclusions,
        final List<Include> inclusions,
        final List<String> params
    ) {
        final List<String> conditions = new ArrayList<>();
        if (!StringUtils.isBlank(where)) {
            conditions.add(where);
        }

        for (final Exclude exc : CollectionUtils.emptyIfNull(exclusions)) {
            final String col = exc.getName();
            if (StringUtils.isEmpty(col)) {
                continue;
            }
            if (exc.getEquals() != null) {
                conditions.add("(" + col + " != ? OR " + col + " IS NULL)");
                params.add(exc.getEquals());
            }
            if (StringUtils.isNotEmpty(exc.getLike())) {
                conditions.add("(" + col + " NOT LIKE ? OR " + col + " IS NULL)");
                params.add(exc.getLike());
            }
            final List<String> in = exc.getInList();
            if (!in.isEmpty()) {
                conditions.add("(" + col + " NOT IN (" + getPlaceholders(in.size()) + ") OR " + col + " IS NULL)");
                params.addAll(in);
            }
            if (exc.isMatchNull()) {
                conditions.add(col + " IS NOT NULL");
            }
        }

        final List<String> anyOf = new ArrayList<>();
        for (final Include inc : CollectionUtils.emptyIfNull(inclusions)) {
            final String col = inc.getName();
            if (StringUtils.isEmpty(col)) {
                continue;
            }
            if (inc.getEquals() != null) {
                anyOf.add(col + " = ?");
                params.add(inc.getEquals());
            }
            if (StringUtils.isNotEmpty(inc.getLike())) {
                anyOf.add(col + " LIKE ?");
                params.add(inc.getLike());
            }
            final List<String> in = inc.getInList();
            if (!in.isEmpty()) {
                anyOf.add(col + " IN (" + getPlaceholders(in.size()) + ")");
                params.addAll(in);
            }
            if (inc.isMatchNull()) {
                anyOf.add(col + " IS NULL");
            }
        }
        if (!anyOf.isEmpty()) {
            conditions.add(String.join(" OR ", anyOf));
        }

        if (conditions.isEmpty()) {
            return "";
        }
        return " WHERE (" + String.join(") AND (", conditions) + ")";
    }

    private static String getPlaceholders(final int count) {
        return "?" + StringUtils.repeat(", ?", count - 1);
    }

    /**
     * Running totals for a progress bar over consecutive insert operations.
     */
    private static class InsertCounts {
        int inserted;
        int updated;
        int skipped;

        /**
         * Lists only the non-zero counts, keeping the progress bar's message
         * short enough not to be cut off.
         */
        @Override
        public String toString() {
            final List<String> parts = new ArrayList<>();
            if (inserted > 0) {
                parts.add(inserted + " inserted");
            }
            if (updated > 0) {
                parts.add(updated + " updated");
            }
            if (skipped > 0) {
                parts.add(skipped + " skipped");
            }
            return String.join(", ", parts);
        }
    }

    /**
     * Runs consecutive delete operations under one progress bar, stepping
     * once per DELETE statement.
     *
     * @param table
     * @param deletes
     * @throws DatabaseException
     */
    private void runDeletes(final Table table, final List<Delete> deletes) throws DatabaseException {
        try (ProgressBar pb = new ProgressBar("Deleting from table " + table.getName() + "...", deletes.size())) {
            long deleted = 0;
            for (final Delete delete : deletes) {
                deleted += deleteRows(table, delete);
                pb.step();
                pb.setExtraMessage(deleted + " rows");
            }
        }
    }

    /**
     * Runs consecutive insert operations under one progress bar, stepping
     * once per row.
     *
     * @param table
     * @param inserts
     * @throws DatabaseException
     */
    private void runInserts(final Table table, final List<Insert> inserts) throws DatabaseException {
        final int total = inserts.stream().mapToInt((i) -> i.getRows().size()).sum();
        final InsertCounts counts = new InsertCounts();
        try (ProgressBar pb = new ProgressBar("Inserting into table " + table.getName() + "...", total)) {
            for (final Insert insert : inserts) {
                insertRows(table, insert, pb, counts);
            }
        }
        log.info("Table [{}]. Rows {}", table.getName(), counts);
    }

    /**
     * Runs a DELETE for the rows matched by the passed delete operation.
     *
     * @param table
     * @param delete
     * @return the number of rows deleted
     * @throws DatabaseException
     */
    private int deleteRows(final Table table, final Delete delete) throws DatabaseException {

        final List<String> params = new LinkedList<>();
        final String whereClause = getWhereClause(
            delete.getWhere(), delete.getExclusions(), delete.getInclusions(), params
        );
        // Exclusions or inclusions without a column name produce no SQL, which
        // would otherwise turn into an unconditional delete.
        if (!delete.isAll() && whereClause.isEmpty()) {
            throw new DatabaseException(
                "Refusing to delete all rows from table " + table.getName()
                + " without all=\"true\" on its <delete>"
            );
        }

        final String sql = "DELETE FROM " + table.getName() + whereClause;
        log.info("Table [{}]. Deleting rows ...", table.getName());
        log.debug("Deleting with: {}", sql);
        if (!params.isEmpty()) {
            log.debug("\t - with parameters: {}", StringUtils.join(params, ','));
        }

        final Connection updateCon = dbFactory.getUpdateConnection();
        try (PreparedStatement stmt = updateCon.prepareStatement(sql)) {
            int paramIndex = 1;
            for (final String param : params) {
                stmt.setString(paramIndex, param);
                ++paramIndex;
            }
            final int deleted = stmt.executeUpdate();
            updateCon.commit();
            log.info("Table [{}]. Deleted {} rows", table.getName(), deleted);
            return deleted;
        } catch (SQLException ex) {
            log.error(ex.toString());
            throw new DatabaseException("Exception deleting from table " + table.getName(), ex);
        }
    }

    /**
     * Removes every row from the passed table with TRUNCATE TABLE.
     *
     * @param table
     * @throws DatabaseException
     */
    private void truncateTable(final Table table) throws DatabaseException {
        log.info("Table [{}]. Truncating ...", table.getName());
        final Connection updateCon = dbFactory.getUpdateConnection();
        try (Statement stmt = updateCon.createStatement()) {
            stmt.executeUpdate("TRUNCATE TABLE " + table.getName());
            updateCon.commit();
            System.out.println("Truncated table " + table.getName());
        } catch (SQLException ex) {
            log.error(ex.toString());
            throw new DatabaseException("Exception truncating table " + table.getName(), ex);
        }
    }

    /**
     * Returns true if every column of the passed anonymize operation is set
     * to a constant without per-row conditions (exclusions, inclusions or
     * skip-empty), so it can run as a single UPDATE.
     *
     * @param anonymize
     * @return
     */
    boolean isSetBased(final Anonymize anonymize) {
        return anonymize.getColumns().stream().allMatch((c) ->
            c.isConstant()
            && c.getExclusions().isEmpty()
            && CollectionUtils.isEmpty(c.getInclusions())
        );
    }

    /**
     * Sets the constant columns of the passed anonymize operation with a
     * single UPDATE limited by its where clause, exclusions and inclusions.
     *
     * @param table
     * @param anonymize
     * @throws DatabaseException
     */
    private void updateConstants(final Table table, final Anonymize anonymize) throws DatabaseException {

        final Map<String, Column> columns = new LinkedHashMap<>();
        for (final Column column : anonymize.getColumns()) {
            columns.putIfAbsent(column.getName(), column);
        }
        final List<String> params = new LinkedList<>();
        final String whereClause = getWhereClause(
            anonymize.getWhere(), anonymize.getExclusions(), anonymize.getInclusions(), params
        );
        final String sql = "UPDATE " + table.getName() + " SET "
            + String.join(" = ?, ", columns.keySet()) + " = ?" + whereClause;
        log.info("Table [{}]. Setting constant values ...", table.getName());
        log.debug("Updating with: {}", sql);

        final Connection updateCon = dbFactory.getUpdateConnection();
        try (ProgressBar pb = new ProgressBar("Anonymizing table " + table.getName() + "...", 1);
            PreparedStatement stmt = updateCon.prepareStatement(sql)) {
            int paramIndex = 1;
            for (final Column column : columns.values()) {
                final Object value = column.getConstantValue();
                if (value == null) {
                    stmt.setNull(paramIndex, Types.NULL);
                } else {
                    stmt.setObject(paramIndex, value);
                }
                ++paramIndex;
            }
            for (final String param : params) {
                stmt.setString(paramIndex, param);
                ++paramIndex;
            }
            final int updated = stmt.executeUpdate();
            updateCon.commit();
            pb.step();
            pb.setExtraMessage(updated + " rows");
            log.info("Table [{}]. Updated {} rows", table.getName(), updated);
        } catch (SQLException ex) {
            log.error(ex.toString());
            throw new DatabaseException("Exception updating table " + table.getName(), ex);
        }
    }

    /**
     * Returns the SQL type of each passed column, read from the table's
     * metadata so values can be converted by the driver.
     *
     * @param con
     * @param table
     * @param columns
     * @return
     * @throws SQLException
     */
    private Map<String, Integer> getColumnSqlTypes(
        final Connection con,
        final Table table,
        final List<String> columns
    ) throws SQLException {
        final String sql = "SELECT " + String.join(", ", columns) + " FROM " + table.getName() + " WHERE 1 = 0";
        final Map<String, Integer> types = new HashMap<>();
        try (PreparedStatement stmt = con.prepareStatement(sql);
            ResultSet rs = stmt.executeQuery()) {
            final ResultSetMetaData meta = rs.getMetaData();
            for (int i = 0; i < columns.size(); ++i) {
                types.put(columns.get(i), meta.getColumnType(i + 1));
            }
        }
        return types;
    }

    /**
     * Returns a cached prepared statement for the passed SQL.
     *
     * @param con
     * @param statements
     * @param sql
     * @return
     * @throws SQLException
     */
    private PreparedStatement getStatement(
        final Connection con,
        final Map<String, PreparedStatement> statements,
        final String sql
    ) throws SQLException {
        PreparedStatement stmt = statements.get(sql);
        if (stmt == null) {
            log.debug("Preparing: {}", sql);
            stmt = con.prepareStatement(sql);
            statements.put(sql, stmt);
        }
        return stmt;
    }

    /**
     * Binds the passed insert values starting at paramIndex, converting each
     * to its column's SQL type.
     *
     * @return the next parameter index
     */
    private int bindInsertValues(
        final PreparedStatement stmt,
        int paramIndex,
        final List<Insert.Value> values,
        final Map<String, Integer> types
    ) throws SQLException {
        for (final Insert.Value value : values) {
            final int sqlType = types.get(value.getColumn());
            final String literal = value.getLiteralValue();
            if (literal == null) {
                stmt.setNull(paramIndex, sqlType);
            } else {
                stmt.setObject(paramIndex, literal, sqlType);
            }
            ++paramIndex;
        }
        return paramIndex;
    }

    private static List<Insert.Value> getRowValues(final Insert.Row row, final List<String> columns, final boolean in) {
        return row.getValues().stream()
            .filter((v) -> columns.contains(v.getColumn()) == in)
            .collect(Collectors.toList());
    }

    /**
     * Builds the condition matching a row's values for the match columns,
     * adding the non-null values to bind to the passed list.
     *
     * @param row
     * @param matchColumns
     * @param bindValues
     * @return
     */
    private static String getMatchCondition(
        final Insert.Row row,
        final List<String> matchColumns,
        final List<Insert.Value> bindValues
    ) {
        final List<String> conditions = new ArrayList<>();
        for (final Insert.Value value : getRowValues(row, matchColumns, true)) {
            if (value.getLiteralValue() == null) {
                conditions.add(value.getColumn() + " IS NULL");
            } else {
                conditions.add(value.getColumn() + " = ?");
                bindValues.add(value);
            }
        }
        return String.join(" AND ", conditions);
    }

    private boolean rowExists(
        final Connection con,
        final Map<String, PreparedStatement> statements,
        final Table table,
        final Insert.Row row,
        final List<String> matchColumns,
        final Map<String, Integer> types
    ) throws SQLException {
        final List<Insert.Value> bindValues = new ArrayList<>();
        final String sql = "SELECT COUNT(*) FROM " + table.getName()
            + " WHERE " + getMatchCondition(row, matchColumns, bindValues);
        final PreparedStatement stmt = getStatement(con, statements, sql);
        bindInsertValues(stmt, 1, bindValues, types);
        try (ResultSet rs = stmt.executeQuery()) {
            return rs.next() && rs.getInt(1) > 0;
        }
    }

    /**
     * Updates the rows matching the passed row's match column values with its
     * other values.
     *
     * @return false if the row has no values besides its match columns
     */
    private boolean updateMatchingRows(
        final Connection con,
        final Map<String, PreparedStatement> statements,
        final Table table,
        final Insert.Row row,
        final List<String> matchColumns,
        final Map<String, Integer> types
    ) throws SQLException {
        final List<Insert.Value> setValues = getRowValues(row, matchColumns, false);
        if (setValues.isEmpty()) {
            return false;
        }
        final List<Insert.Value> bindValues = new ArrayList<>();
        final String sql = "UPDATE " + table.getName() + " SET "
            + setValues.stream().map((v) -> v.getColumn() + " = ?").collect(Collectors.joining(", "))
            + " WHERE " + getMatchCondition(row, matchColumns, bindValues);
        final PreparedStatement stmt = getStatement(con, statements, sql);
        final int paramIndex = bindInsertValues(stmt, 1, setValues, types);
        bindInsertValues(stmt, paramIndex, bindValues, types);
        stmt.executeUpdate();
        return true;
    }

    private void insertRow(
        final Connection con,
        final Map<String, PreparedStatement> statements,
        final Table table,
        final Insert.Row row,
        final Map<String, Integer> types
    ) throws SQLException {
        final List<String> columns = row.getColumnNames();
        final String sql = "INSERT INTO " + table.getName() + " (" + String.join(", ", columns)
            + ") VALUES (" + getPlaceholders(columns.size()) + ")";
        final PreparedStatement stmt = getStatement(con, statements, sql);
        bindInsertValues(stmt, 1, row.getValues(), types);
        stmt.executeUpdate();
    }

    /**
     * Inserts the rows of the passed insert operation in order, in a single
     * transaction that's rolled back if any row fails.  Rows with match
     * columns are looked up first, and skipped, updated or reported as an
     * error if they already exist, per the insert's if-exists setting.
     *
     * @param table
     * @param insert
     * @param pb stepped once per row
     * @param counts updated per row
     * @throws DatabaseException
     */
    private void insertRows(
        final Table table,
        final Insert insert,
        final ProgressBar pb,
        final InsertCounts counts
    ) throws DatabaseException {

        log.info("Table [{}]. Inserting rows ...", table.getName());
        final Connection updateCon = dbFactory.getUpdateConnection();
        final List<String> matchColumns = insert.getMatchColumns(table);
        final Map<String, PreparedStatement> statements = new HashMap<>();
        try {
            final Map<String, Integer> types = getColumnSqlTypes(updateCon, table, insert.getColumnNames());
            for (final Insert.Row row : insert.getRows()) {
                if (matchColumns.isEmpty()
                    || !rowExists(updateCon, statements, table, row, matchColumns, types)) {
                    insertRow(updateCon, statements, table, row, types);
                    ++counts.inserted;
                } else if (insert.getIfExists() == Insert.IfExists.SKIP) {
                    ++counts.skipped;
                } else if (insert.getIfExists() == Insert.IfExists.UPDATE) {
                    if (updateMatchingRows(updateCon, statements, table, row, matchColumns, types)) {
                        ++counts.updated;
                    } else {
                        ++counts.skipped;
                    }
                } else {
                    throw new DatabaseException(
                        "A row matching " + getRowValues(row, matchColumns, true).stream()
                            .map((v) -> v.getColumn() + "=" + v.getLiteralValue())
                            .collect(Collectors.joining(", "))
                        + " already exists in table " + table.getName()
                    );
                }
                pb.step();
                pb.setExtraMessage(counts.toString());
            }
            updateCon.commit();
        } catch (SQLException | DatabaseException ex) {
            log.error(ex.toString());
            try {
                updateCon.rollback();
            } catch (SQLException rollbackEx) {
                log.error("Rollback failed: {}", rollbackEx.toString());
            }
            if (ex instanceof DatabaseException) {
                throw (DatabaseException) ex;
            }
            throw new DatabaseException("Exception inserting into table " + table.getName(), ex);
        } finally {
            for (final PreparedStatement stmt : statements.values()) {
                try {
                    stmt.close();
                } catch (SQLException ex) {
                    log.error(ex.toString());
                }
            }
        }
    }

    /**
     * Returns true if the current column's value shouldn't be anonymized: it
     * matches one of the column's exclusions, or the column has inclusions
     * and it matches none of them.
     *
     * @param row
     * @param column
     * @return
     * @throws SQLException
     */
    boolean isExcludedColumn(final ResultSet row, final Column column) throws SQLException {

        for (final Exclude exc : column.getExclusions()) {
            if (exc.matches(getMatchValue(row, column, exc))) {
                return true;
            }
        }

        boolean hasInclusions = false;
        for (final Include inc : CollectionUtils.emptyIfNull(column.getInclusions())) {
            if (!inc.hasConditions()) {
                continue;
            }
            hasInclusions = true;
            if (inc.matches(getMatchValue(row, column, inc))) {
                return false;
            }
        }
        return hasInclusions;
    }

    private String getMatchValue(final ResultSet row, final Column column, final Match match) throws SQLException {
        final String name = StringUtils.isEmpty(match.getName()) ? column.getName() : match.getName();
        return row.getString(name);
    }

    /**
     * Returns the passed colValue truncated to the column's size in the table.
     *
     * @param colValue
     * @param colName
     * @param columnMetaData
     * @return
     * @throws SQLException
     */
    private Object getTruncatedColumnValue(final Object colValue, final String colName, final TableMetaData tableMetaData) throws SQLException {
        final ColumnMetaData col = tableMetaData.getColumn(colName);
        final int colSize = col.getColumnSize();
        final Class clazz = col.getColumnType();
        if (clazz.equals(String.class) && colValue.toString().length() > colSize) {
            return colValue.toString().substring(0, colSize);
        }
        return colValue;
    }

    /**
     * Anonymizes a row of columns.
     *
     * Sets query parameters on the passed updateStmt - this includes the key
     * values - and calls anonymization functions for the columns.
     *
     * @param updateStmt
     * @param tableColumns
     * @param keyNames
     * @param db
     * @param row
     * @param columnMetaData
     * @throws SQLException
     * @throws NoSuchMethodException
     * @throws SecurityException
     * @throws IllegalAccessException
     * @throws IllegalArgumentException
     * @throws InvocationTargetException
     */
    private void anonymizeRow(
        final PreparedStatement updateStmt,
        final Collection<Column> tableColumns,
        final Collection<String> keyNames,
        final ResultSet row,
        final TableMetaData tableMetaData,
        final Map<String, Set<String>> uniqueValues,
        final Set<String> otherTypeColumns
    ) throws SQLException,
             NoSuchMethodException,
             SecurityException,
             IllegalAccessException,
             IllegalArgumentException,
             InvocationTargetException,
             DatabaseException,
             InstantiationException {

        int fieldIndex = 0;
        final Map<String, Integer> columnIndexes = new HashMap<>(tableColumns.size());
        final Set<String> anonymized = new HashSet<>(tableColumns.size());

        
        log.debug("Temporary debug line: before Column loop  ");
        
        for (final Column column : tableColumns) {
            final String columnName = column.getName();
            if (anonymized.contains(columnName)) {
                continue;
            }
            if (!columnIndexes.containsKey(columnName)) {
                final int columnIndex = ++fieldIndex;
                columnIndexes.put(columnName, columnIndex);
            }
            final boolean otherType = otherTypeColumns.contains(columnName.toLowerCase(Locale.ROOT));
            if (isExcludedColumn(row, column)) {
                final String columnValue = row.getString(columnName);
                if (otherType) {
                    updateStmt.setObject(columnIndexes.get(columnName), columnValue, Types.OTHER);
                } else {
                    updateStmt.setString(columnIndexes.get(columnName), columnValue);
                }
                log.debug("Excluding column: " + columnName + " with value: " + columnValue);
                continue;
            }

            log.debug("Invoking column plan for {}", columnName);
            anonymized.add(columnName);
            Object colValue = getNewColumnValue(column, row, tableMetaData);
            final Set<String> used = uniqueValues.get(columnName);
            if (used != null) {
                int attempts = 1;
                while (colValue != null && used.contains(getUniqueKey(colValue))) {
                    if (attempts == MAX_UNIQUE_ATTEMPTS) {
                        throw new DatabaseException(
                            "Unique column " + columnName + " got no unused value in "
                            + MAX_UNIQUE_ATTEMPTS + " attempts, its plan may not produce enough distinct values"
                        );
                    }
                    colValue = getNewColumnValue(column, row, tableMetaData);
                    ++attempts;
                }
                if (colValue != null) {
                    used.add(getUniqueKey(colValue));
                }
            }
            log.debug("colValue = " + colValue);
            log.debug("type= " + (colValue != null ? colValue.getClass() : "null"));
            if (colValue == null) {
                updateStmt.setNull(columnIndexes.get(columnName), Types.NULL);
            } else if (otherType) {
                updateStmt.setObject(columnIndexes.get(columnName), colValue, Types.OTHER);
            } else {
                updateStmt.setObject(columnIndexes.get(columnName), colValue);
            }
        }

        int whereIndex = fieldIndex;
        for (final String key : keyNames) {
            updateStmt.setObject(++whereIndex, row.getObject(key));
        }

        updateStmt.addBatch();
    }

    /**
     * Returns the lower-cased names of PostgreSQL json and jsonb columns in
     * the passed result set, which must be bound as Types.OTHER since
     * PostgreSQL rejects them as strings.
     */
    private Set<String> getOtherTypeColumns(final ResultSet rs) throws SQLException {
        final Set<String> columns = new HashSet<>();
        if (!"postgresql".equalsIgnoreCase(dbFactory.getVendorName())) {
            return columns;
        }
        final ResultSetMetaData meta = rs.getMetaData();
        for (int i = 1; i <= meta.getColumnCount(); ++i) {
            final String typeName = meta.getColumnTypeName(i);
            if ("json".equalsIgnoreCase(typeName) || "jsonb".equalsIgnoreCase(typeName)) {
                columns.add(meta.getColumnName(i).toLowerCase(Locale.ROOT));
            }
        }
        return columns;
    }

    /**
     * Returns the column's new value for the row, truncated to fit the column.
     */
    private Object getNewColumnValue(final Column column, final ResultSet row, final TableMetaData tableMetaData)
        throws SQLException,
        IllegalAccessException,
        InvocationTargetException,
        InstantiationException {

        final Object value = column.getNewValue(row);
        // Truncating would leave invalid JSON; better the database reject it.
        if (value == null || column.isJson()) {
            return value;
        }
        return getTruncatedColumnValue(value, column.getName(), tableMetaData);
    }

    /**
     * Returns the key a unique column's values are compared by.  Case and
     * trailing spaces are ignored, as in many databases' unique keys, so a
     * value the database might consider a duplicate is never accepted.
     */
    private static String getUniqueKey(final Object value) {
        return StringUtils.stripEnd(String.valueOf(value), " ").toLowerCase(Locale.ROOT);
    }

    /**
     * Loads every value currently held by the passed table's unique columns,
     * including rows the anonymize operation won't touch, so a new value
     * can't conflict with them.
     *
     * @return the keys of each unique column's values, by column name
     */
    private Map<String, Set<String>> loadUniqueValues(final Table table, final List<Column> columns) throws SQLException {
        final Map<String, Set<String>> values = new HashMap<>();
        for (final Column column : columns) {
            if (!column.isUnique() || values.containsKey(column.getName())) {
                continue;
            }
            final Set<String> existing = new HashSet<>();
            final String sql = "SELECT DISTINCT " + column.getName() + " FROM " + table.getName();
            try (Statement stmt = dbFactory.getConnection().createStatement();
                ResultSet rs = stmt.executeQuery(sql)) {
                while (rs.next()) {
                    final String value = rs.getString(1);
                    if (value != null) {
                        existing.add(getUniqueKey(value));
                    }
                }
            }
            log.info(
                "Table [{}]. Loaded {} existing values of unique column {}",
                table.getName(), existing.size(), column.getName()
            );
            values.put(column.getName(), existing);
        }
        return values;
    }

    /**
     * Anonymization function for a single table.
     *
     * Sets up queries, loops over columns and anonymizes columns for the passed
     * Table's anonymize operation.
     *
     * @param table
     * @param anonymize
     */
    private void anonymizeTable(final Table table, final Anonymize anonymize) throws DatabaseException, InstantiationException {

        if (StringUtils.isBlank(anonymize.getWhere())) {
            log.info("Table [" + table.getName() + "]. Start ...");
        } else {
            log.info("Table [" + table.getName() + ", where=" + anonymize.getWhere() + "]. Start ...");
        }

        final List<Column> tableColumns = anonymize.getColumns();
        // colNames is looked up with contains, and iterated over.  Using LinkedHashSet means
        // duplicate column names won't be added to the query, so a check in the column loop
        // below was created to ensure a reasonable warning message is logged if that happens.
        final Set<String> colNames = new LinkedHashSet<>(tableColumns.size());
        // keyNames is only iterated over, so no need for a hash set
        final List<String> keyNames = table.getPrimaryKeyColumnNames();

        fillColumnNames(anonymize, colNames);

        // required in this scope for 'catch' block
        PreparedStatement countQuery = null;
        PreparedStatement selectStmt = null;
        PreparedStatement updateStmt = null;
        ResultSet rs = null;
        final Connection updateCon = dbFactory.getUpdateConnection();

        try {

            countQuery = getSelectQueryStatement(dbFactory, table, anonymize, null, List.of("COUNT(*)"));
            rs = countQuery.executeQuery();
            int total = 0;
            if (rs.next()) {
                total = rs.getInt(1);
            }
            rs.close();

            final Map<String, Set<String>> uniqueValues = loadUniqueValues(table, tableColumns);

            selectStmt = getSelectQueryStatement(dbFactory, table, anonymize, keyNames, colNames);
            rs = selectStmt.executeQuery();

            final TableMetaData tableMetaData = dbFactory.fetchMetaData().getMetaDataFor(rs);
            final Set<String> otherTypeColumns = getOtherTypeColumns(rs);
            for (final Column column : tableColumns) {
                column.setInvalidJsonCount(0);
            }

            final String updateString = getUpdateQuery(table, colNames, keyNames);
            updateStmt = updateCon.prepareStatement(updateString);

            int batchCounter = 0;
            int rowCount = 0;

            try (ProgressBar pb = new ProgressBar("Anonymizing table " + table.getName() + "...", total)) {
                while (rs.next()) {
                    anonymizeRow(updateStmt, tableColumns, keyNames, rs, tableMetaData, uniqueValues, otherTypeColumns);
                    batchCounter++;
                    if (batchCounter == batchSize) {
                        updateStmt.executeBatch();
                        updateCon.commit();
                        batchCounter = 0;
                    }
                    pb.step();
                    rowCount++;
                }
            }

            log.debug("Rows processed: " + rowCount);

            updateStmt.executeBatch();
            log.debug("Batch executed");
            updateCon.commit();
            log.debug("Commit");
            selectStmt.close();
            updateStmt.close();
            rs.close();
            log.debug("Closing open resources");

            for (final Column column : tableColumns) {
                if (column.getInvalidJsonCount() > 0) {
                    log.warn(
                        "Table [{}]. {} values of column {} weren't valid JSON and were left unchanged",
                        table.getName(), column.getInvalidJsonCount(), column.getName()
                    );
                }
            }

        } catch (SQLException | NoSuchMethodException | SecurityException | IllegalAccessException |
                 IllegalArgumentException | InvocationTargetException | DataDefenderException ex ) {
            log.error(ex.toString());
            if (ex.getCause() != null) {
                log.error(ex.getCause().toString());
            }
            throw new DatabaseException("Exception anonymizing table", ex);
        } finally {
            try {
                if (countQuery != null) {
                    countQuery.close();
                }
                if (selectStmt != null) {
                    selectStmt.close();
                }
                if (updateStmt != null) {
                    updateStmt.close();
                }
                if (rs != null) {
                    rs.close();
                }
            } catch (SQLException sqlex) {
                log.error(sqlex.toString());
            }
        }

        log.info("Table " + table.getName() + ". End ...");
        log.info("");
    }

    /**
     * Runs the passed SQL statement on the update connection and commits.
     *
     * @param execute
     * @throws DatabaseException
     */
    private void executeStatement(final Execute execute) throws DatabaseException {
        log.info("Executing: {}", execute.getSql());
        final Connection updateCon = dbFactory.getUpdateConnection();
        try (Statement stmt = updateCon.createStatement()) {
            stmt.execute(execute.getSql());
            updateCon.commit();
            System.out.println("Executed: " + StringUtils.normalizeSpace(execute.getSql()));
        } catch (SQLException ex) {
            log.error(ex.toString());
            throw new DatabaseException("Exception executing statement: " + execute.getSql(), ex);
        }
    }

    /**
     * Returns the operations of the same class as the one at start that
     * directly follow it, including it.
     */
    private static <T extends TableOperation> List<T> getConsecutive(
        final List<TableOperation> operations,
        final int start,
        final Class<T> type
    ) {
        final List<T> run = new ArrayList<>();
        for (int i = start; i < operations.size() && type.isInstance(operations.get(i)); ++i) {
            run.add(type.cast(operations.get(i)));
        }
        return run;
    }

    /**
     * Runs the passed table's operations in order.  Consecutive deletes and
     * consecutive inserts each share a progress bar.
     *
     * @param table
     * @throws DataDefenderException
     * @throws InstantiationException
     */
    private void runTable(final Table table) throws DataDefenderException, InstantiationException {
        final List<TableOperation> operations = table.getOperations();
        int index = 0;
        while (index < operations.size()) {
            final TableOperation operation = operations.get(index);
            if (operation instanceof Delete) {
                final List<Delete> deletes = getConsecutive(operations, index, Delete.class);
                runDeletes(table, deletes);
                index += deletes.size();
                continue;
            }
            if (operation instanceof Insert) {
                final List<Insert> inserts = getConsecutive(operations, index, Insert.class);
                runInserts(table, inserts);
                index += inserts.size();
                continue;
            }
            ++index;
            if (operation instanceof Anonymize) {
                final Anonymize anonymize = (Anonymize) operation;
                if (isSetBased(anonymize)) {
                    updateConstants(table, anonymize);
                } else {
                    anonymizeTable(table, anonymize);
                }
            } else if (operation instanceof Truncate) {
                truncateTable(table);
            } else if (operation instanceof Execute) {
                executeStatement((Execute) operation);
            } else {
                throw new IllegalStateException(
                    "Unsupported table operation: " + operation.getClass().getName()
                );
            }
        }
    }

    @Override
    public void anonymize() throws DataDefenderException, InstantiationException {
        log.info("Anonymizing data for project: {} version: {}", requirement.getProject(), requirement.getVersion());
        for (final RequirementStep step : requirement.getFilteredSteps(tables)) {
            if (step instanceof Execute) {
                executeStatement((Execute) step);
            } else if (step instanceof Table) {
                runTable((Table) step);
            } else {
                throw new IllegalStateException(
                    "Unsupported requirement step: " + step.getClass().getName()
                );
            }
        }
    }
}
