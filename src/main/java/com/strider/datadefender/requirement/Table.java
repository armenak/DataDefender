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
import java.util.List;
import java.util.stream.Collectors;

import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.XmlElements;

import lombok.AccessLevel;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import org.apache.commons.collections4.CollectionUtils;

/**
 * JAXB class that defines parameter table in Requirement.xml file
 *
 * @author Armenak Grigoryan
 */
@XmlAccessorType(XmlAccessType.NONE)
@Data
@EqualsAndHashCode(callSuper = true)
public class Table extends Switchable implements RequirementStep {

    @XmlAttribute
    private String name;

    @XmlAttribute(name = "primary-key")
    private String primaryKey;

    @XmlElementWrapper(name = "primary-key")
    @XmlElement(name = "key")
    private List<String> primaryKeys;

    @XmlElements({
        @XmlElement(name = "delete", type = Delete.class),
        @XmlElement(name = "anonymize", type = Anonymize.class),
        @XmlElement(name = "insert", type = Insert.class),
        @XmlElement(name = "truncate", type = Truncate.class),
        @XmlElement(name = "execute", type = Execute.class)
    })
    private List<TableOperation> operations = new ArrayList<>();

    /*
     * Version 2.0 places these directly under <table>.  They're moved into an
     * Anonymize operation after unmarshalling and aren't otherwise used.
     */
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @XmlElement(name = "where")
    private String v2Where;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @XmlElementWrapper(name = "exclusions")
    @XmlElement(name = "exclude")
    private List<Exclude> v2Exclusions;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @XmlElementWrapper(name = "columns")
    @XmlElement(name = "column")
    private List<Column> v2Columns;

    public Table() {
    }

    public Table(String name) {
        this.name = name;
    }

    public List<String> getPrimaryKeyColumnNames() {
        if (CollectionUtils.isNotEmpty(primaryKeys)) {
            return primaryKeys;
        }
        return List.of(primaryKey);
    }

    /**
     * Returns the operations of the passed type, in document order.
     *
     * @param <T>
     * @param type
     * @return
     */
    public <T extends TableOperation> List<T> getOperations(final Class<T> type) {
        return operations.stream()
            .filter(type::isInstance)
            .map(type::cast)
            .collect(Collectors.toList());
    }

    @Override
    public void afterUnmarshal(final Unmarshaller unmarshaller, final Object parent) throws RequirementException {
        super.afterUnmarshal(unmarshaller, parent);
        if (v2Columns != null) {
            final List<Include> v2Inclusions = Exclude.moveV2Inclusions(v2Exclusions);
            operations.add(new Anonymize(v2Where, v2Exclusions, v2Inclusions, v2Columns));
            v2Where = null;
            v2Exclusions = null;
            v2Columns = null;
        }
    }
}
