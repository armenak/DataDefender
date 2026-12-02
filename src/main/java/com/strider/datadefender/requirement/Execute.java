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

import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlValue;

import org.apache.commons.lang3.StringUtils;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * JAXB class for &lt;execute&gt; elements, each running one SQL statement.
 *
 * Under a &lt;table&gt; it runs or is skipped along with the table when the
 * tables to process are limited.  Directly under &lt;tables&gt; it always
 * runs, so setup and teardown statements aren't skipped.
 *
 * @author Zaahid Bateson
 */
@XmlAccessorType(XmlAccessType.NONE)
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
public class Execute extends Switchable implements RequirementStep, TableOperation {

    @XmlValue
    private String sql;

    public Execute(final String sql) {
        this.sql = sql;
    }

    public void validate() throws RequirementException {
        if (StringUtils.isBlank(sql)) {
            throw new RequirementException("An <execute> needs an SQL statement");
        }
    }

    @Override
    public void afterUnmarshal(final Unmarshaller unmarshaller, final Object parent) throws RequirementException {
        super.afterUnmarshal(unmarshaller, parent);
        validate();
    }
}
