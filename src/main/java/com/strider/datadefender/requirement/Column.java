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

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.InvalidJsonException;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.PathNotFoundException;
import com.jayway.jsonpath.spi.json.JacksonJsonProvider;
import com.jayway.jsonpath.spi.mapper.JacksonMappingProvider;
import com.strider.datadefender.requirement.plan.Plan;
import com.strider.datadefender.requirement.plan.PlanRef;
import java.lang.reflect.InvocationTargetException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.ClassUtils;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.extern.log4j.Log4j2;

import static java.util.Collections.unmodifiableList;
import org.apache.commons.beanutils.ConvertUtils;

/**
 * JAXB class that defines column elements in Requirement.xml file
 *
 * @author Armenak Grigoryan
 */
@Log4j2
@Data
@EqualsAndHashCode(callSuper = true)
@XmlAccessorType(XmlAccessType.NONE)
public class Column extends Switchable implements PlanOwner {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper()
        .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    // Jackson keeps key order and number formats of values the paths don't
    // select.
    private static final Configuration JSON_CONFIG = Configuration.builder()
        .jsonProvider(new JacksonJsonProvider(JSON_MAPPER))
        .mappingProvider(new JacksonMappingProvider(JSON_MAPPER))
        .build();

    /**
     * Carries a plan's checked exception out of a json-path map function.
     */
    private static class PlanFailure extends RuntimeException {
        PlanFailure(final Exception cause) {
            super(cause);
        }
    }

    @XmlAttribute
    private String name;

    @XmlAttribute(name = "skip-empty")
    private boolean ignoreEmpty = true;

    @XmlJavaTypeAdapter(ClassAdapter.class)
    @XmlAttribute
    private Class<?> type = String.class;

    /**
     * Retries the plan until its value isn't one the column already holds or
     * was already given, so a unique key never conflicts.
     */
    @XmlAttribute
    private boolean unique;

    @XmlElementWrapper(name = "exclusions")
    @XmlElement(name = "exclude")
    private List<Exclude> exclusions;

    @XmlElementWrapper(name = "inclusions")
    @XmlElement(name = "include")
    private List<Include> inclusions;

    @XmlElement
    private Plan plan;

    @XmlElement(name = "plan-ref")
    private PlanRef planRef;

    @XmlElement(name = "value")
    private Literal value;

    @XmlElementWrapper(name = "json")
    @XmlElement(name = "path")
    private List<JsonPathPlan> jsonPaths;

    /**
     * Values that weren't valid JSON and were left unchanged.
     */
    private int invalidJsonCount;

    public Column() {
    }

    public Column(String name) {
        this.name = name;
    }

    @Override
    public void afterUnmarshal(final Unmarshaller unmarshaller, final Object parent) throws RequirementException {
        super.afterUnmarshal(unmarshaller, parent);
        if (unique && isConstant()) {
            throw new RequirementException(
                "Column " + name + " can't be unique=\"true\" with a <value>, every row would get the same value"
            );
        }
        if (unique && isJson()) {
            throw new RequirementException("Column " + name + " can't be unique=\"true\" with <json>");
        }
        final List<Include> v2Inclusions = Exclude.moveV2Inclusions(exclusions);
        if (v2Inclusions != null) {
            inclusions = v2Inclusions;
        }
    }

    /**
     * Returns a list of exclusions
     *
     * @return List<Exclude>
     */
    public List<Exclude> getExclusions() {
        final List<Exclude> lst = new ArrayList<>();
        if (!CollectionUtils.isEmpty(exclusions)) {
            lst.addAll(exclusions);
        }
        if (ignoreEmpty) {
            lst.add(new Exclude(true));
        }
        return unmodifiableList(lst);
    }

    /**
     * Returns the plan used by this column, either the one defined under it,
     * or the one referenced by planRef.
     *
     * @return
     */
    public Plan getResolvedPlan() {
        if (planRef != null) {
            return planRef.getRef();
        }
        return plan;
    }

    /**
     * Returns true if the column is set to a literal &lt;value&gt; rather than
     * by a plan.
     *
     * @return
     */
    public boolean isConstant() {
        return value != null;
    }

    /**
     * Returns true if the column holds JSON with &lt;json&gt; paths to
     * anonymize, rather than being replaced as a whole.
     *
     * @return
     */
    public boolean isJson() {
        return CollectionUtils.isNotEmpty(jsonPaths);
    }

    /**
     * Returns the column's literal value converted to its type, or null.
     *
     * @return
     */
    public Object getConstantValue() {
        final String literal = value.getLiteralValue();
        if (literal == null) {
            return null;
        }
        return ConvertUtils.convert(literal, type);
    }

    /**
     * Returns the new value for the column: its constant value, or the result
     * of its plan's function chain.
     *
     * @param rs
     * @return
     * @throws SQLException
     * @throws IllegalAccessException
     * @throws InvocationTargetException
     * @throws InstantiationException
     */
    public Object getNewValue(ResultSet rs)
        throws SQLException,
        IllegalAccessException,
        InvocationTargetException,
        InstantiationException {

        if (isConstant()) {
            return getConstantValue();
        }
        if (isJson()) {
            return getNewJsonValue(rs.getString(name));
        }
        return invokeFunctionChain(rs);
    }

    /**
     * Applies the column's JSON paths in order to the passed JSON.  A value
     * that isn't valid JSON is returned unchanged and counted.
     *
     * @param json
     * @return
     */
    public String getNewJsonValue(final String json)
        throws SQLException,
        IllegalAccessException,
        InvocationTargetException,
        InstantiationException {

        if (json == null) {
            return null;
        }
        final DocumentContext doc;
        try {
            doc = JsonPath.using(JSON_CONFIG).parse(json);
        } catch (InvalidJsonException ex) {
            ++invalidJsonCount;
            log.debug("Column {} has a value that isn't valid JSON, leaving it unchanged", name);
            return json;
        }
        for (final JsonPathPlan path : jsonPaths) {
            try {
                doc.map(path.getCompiledPath(), (current, conf) -> {
                    try {
                        return path.getNewValue(current);
                    } catch (SQLException | ReflectiveOperationException ex) {
                        throw new PlanFailure(ex);
                    }
                });
            } catch (PathNotFoundException ex) {
                log.debug("JSON path {} not found in column {}", path.getSelect(), name);
            } catch (PlanFailure ex) {
                final Throwable cause = ex.getCause();
                if (cause instanceof SQLException) {
                    throw (SQLException) cause;
                } else if (cause instanceof IllegalAccessException) {
                    throw (IllegalAccessException) cause;
                } else if (cause instanceof InvocationTargetException) {
                    throw (InvocationTargetException) cause;
                }
                throw (InstantiationException) cause;
            }
        }
        return doc.jsonString();
    }

    /**
     * Calls all functions defined under Functions in order.
     *
     * @param rs ResultSet
     * @return
     * @throws SQLException
     * @throws IllegalAccessException
     * @throws InvocationTargetException
     * @throws java.lang.InstantiationException
     */
    public Object invokeFunctionChain(ResultSet rs)
        throws SQLException,
        IllegalAccessException,
        InvocationTargetException,
        InstantiationException {

        Object startingValue = null;
        Class<?> argType = getResolvedPlan().getDynamicArgumentType();
        if (argType != null && ClassUtils.isAssignable(ResultSet.class, argType)) {
            startingValue = rs;
        } else {
            startingValue = rs.getObject(name, type);
        }
        return ConvertUtils.convert(getResolvedPlan().invoke(startingValue), type);
    }
}
