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

import com.jayway.jsonpath.InvalidPathException;
import com.jayway.jsonpath.JsonPath;
import com.strider.datadefender.requirement.plan.Plan;
import com.strider.datadefender.requirement.plan.PlanRef;

import java.lang.reflect.InvocationTargetException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;

import lombok.AccessLevel;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * JAXB class for a &lt;path&gt; under a column's &lt;json&gt;: a JSONPath
 * selecting values in the column's JSON, and the plan or literal value that
 * replaces each one.
 *
 * @author Zaahid Bateson
 */
@XmlAccessorType(XmlAccessType.NONE)
@Data
@NoArgsConstructor
public class JsonPathPlan implements PlanOwner {

    @XmlAttribute
    private String select;

    @XmlAttribute(name = "skip-empty")
    private boolean ignoreEmpty = true;

    @XmlElement
    private Plan plan;

    @XmlElement(name = "plan-ref")
    private PlanRef planRef;

    @XmlElement(name = "value")
    private Literal value;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private JsonPath compiledPath;

    public JsonPathPlan(final String select) {
        this.select = select;
    }

    /**
     * Plans are passed the selected value as a string.
     */
    @Override
    public Class<?> getType() {
        return String.class;
    }

    @Override
    public Plan getResolvedPlan() {
        if (planRef != null) {
            return planRef.getRef();
        }
        return plan;
    }

    public JsonPath getCompiledPath() {
        if (compiledPath == null) {
            compiledPath = JsonPath.compile(select);
        }
        return compiledPath;
    }

    /**
     * Returns the replacement for a value the path selected.  Objects and
     * arrays, and empty values with skip-empty, are returned unchanged.
     *
     * @param current the selected value
     * @return
     */
    public Object getNewValue(final Object current)
        throws SQLException,
        IllegalAccessException,
        InvocationTargetException,
        InstantiationException {

        if (current instanceof Map || current instanceof List) {
            return current;
        }
        if (ignoreEmpty && (current == null || "".equals(current))) {
            return current;
        }
        final Object result;
        if (value != null) {
            result = value.getLiteralValue();
        } else {
            result = getResolvedPlan().invoke(current == null ? null : String.valueOf(current));
        }
        return keepJsonType(current, result);
    }

    /**
     * Converts a string result back to the original value's JSON type when it
     * can, so a number stays a number and a boolean a boolean.
     */
    static Object keepJsonType(final Object original, final Object result) {
        if (!(result instanceof String)) {
            return result;
        }
        final String text = (String) result;
        try {
            if (original instanceof Integer || original instanceof Long || original instanceof BigInteger) {
                final BigInteger number = new BigInteger(text.trim());
                return (number.bitLength() < 64) ? (Object) number.longValue() : number;
            }
            if (original instanceof Number) {
                return new BigDecimal(text.trim());
            }
        } catch (NumberFormatException ex) {
            return text;
        }
        if (original instanceof Boolean
            && ("true".equalsIgnoreCase(text.trim()) || "false".equalsIgnoreCase(text.trim()))) {
            return Boolean.valueOf(text.trim());
        }
        return text;
    }

    public void afterUnmarshal(final Unmarshaller unmarshaller, final Object parent) throws RequirementException {
        try {
            getCompiledPath();
        } catch (InvalidPathException ex) {
            throw new RequirementException("Invalid JSON path \"" + select + "\": " + ex.getMessage());
        }
    }
}
