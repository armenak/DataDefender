/*
 *
 * Copyright 2014, Armenak Grigoryan, Matthew Eaton, and individual contributors as indicated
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
 *
 */
package com.strider.datadefender.requirement.file;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.UnmarshalException;
import jakarta.xml.bind.Unmarshaller;
import static jakarta.xml.bind.JAXBContext.newInstance;

import com.strider.datadefender.requirement.Requirement;
import com.strider.datadefender.requirement.registry.ClassAndFunctionRegistry;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;

import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.xml.sax.SAXException;

/**
 * Utility class to help handling requirement objects
 * @author Matthew Eaton
 */
@Log4j2
@RequiredArgsConstructor
public class Loader {

    /**
     * Requirement file versions with a requirement-{version}.xsd schema.
     */
    public static final List<String> SUPPORTED_VERSIONS = List.of("2.0", "3.0");

    /**
     * Version assumed for a file without an anonymizer-version element, so
     * the file fails schema validation with a message naming the element.
     */
    private static final String DEFAULT_VERSION = "2.0";

    private static final String VERSION_ELEMENT = "anonymizer-version";

    private final JAXBContext jaxbContext;
    private final Unmarshaller unmarshaller;

    public Loader() throws JAXBException {

        jaxbContext = newInstance(Requirement.class);
        unmarshaller = jaxbContext.createUnmarshaller();
        unmarshaller.setEventHandler(new JaxbValidationEventHandler());
    }

    /**
     * Returns the schema for the passed requirement file version.
     *
     * @param version a version listed in SUPPORTED_VERSIONS
     * @return
     * @throws SAXException
     */
    public static Schema getSchema(final String version) throws SAXException {
        final SchemaFactory schemaFactory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        return schemaFactory.newSchema(Loader.class.getResource("requirement-" + version + ".xsd"));
    }

    /**
     * Returns the entry in SUPPORTED_VERSIONS numerically equal to the passed
     * version (the schema types it as a double, so "2" is "2.0").
     *
     * @param version
     * @return
     * @throws UnmarshalException if the version isn't supported
     */
    public static String getSupportedVersion(final String version) throws UnmarshalException {
        try {
            final double requested = Double.parseDouble(version.trim());
            for (final String supported : SUPPORTED_VERSIONS) {
                if (Double.parseDouble(supported) == requested) {
                    return supported;
                }
            }
        } catch (NumberFormatException ex) {
            log.debug("Non-numeric anonymizer-version: {}", version);
        }
        throw new UnmarshalException(
            "Unsupported anonymizer-version \"" + version + "\", supported versions: "
            + String.join(", ", SUPPORTED_VERSIONS)
        );
    }

    /**
     * Reads the anonymizer-version element's value from the passed file
     * without validating it.
     *
     * @param requirementFile
     * @return the version, or DEFAULT_VERSION if the element is missing
     * @throws IOException
     * @throws UnmarshalException
     */
    private String readVersion(final String requirementFile) throws IOException, UnmarshalException {
        final XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);

        try (InputStream in = new FileInputStream(new File(requirementFile))) {
            final XMLStreamReader reader = factory.createXMLStreamReader(in);
            try {
                int depth = 0;
                while (reader.hasNext()) {
                    final int event = reader.next();
                    if (event == XMLStreamConstants.START_ELEMENT) {
                        ++depth;
                        if (depth == 2 && VERSION_ELEMENT.equals(reader.getLocalName())) {
                            return reader.getElementText();
                        }
                    } else if (event == XMLStreamConstants.END_ELEMENT) {
                        --depth;
                    }
                }
            } finally {
                reader.close();
            }
        } catch (XMLStreamException ex) {
            throw new UnmarshalException("Unable to read requirement file " + requirementFile, ex);
        }
        return DEFAULT_VERSION;
    }

    /**
     * Load requirement XML file and return a Requirement object representing
     * it.
     *
     * The file is validated against the schema matching its
     * anonymizer-version.
     *
     * @param requirementFile Requirement filename and path
     * @return Requirement object loaded based on file
     * @throws jakarta.xml.bind.JAXBException
     * @throws java.io.FileNotFoundException
     * @throws java.lang.NoSuchMethodException
     * @throws java.lang.InstantiationException
     * @throws java.lang.IllegalAccessException
     * @throws java.lang.reflect.InvocationTargetException
     * @throws org.xml.sax.SAXException
     */
    public Requirement load(final String requirementFile) throws
        FileNotFoundException,
        JAXBException,
        NoSuchMethodException,
        InstantiationException,
        IllegalAccessException,
        IllegalArgumentException,
        InvocationTargetException,
        SAXException {

        Requirement requirement = null;
        log.info("Loading requirement file: {}", requirementFile);

        final String version;
        try {
            version = getSupportedVersion(readVersion(requirementFile));
        } catch (FileNotFoundException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new UnmarshalException("Unable to read requirement file " + requirementFile, ex);
        }
        log.debug("Validating against requirement schema version {}", version);

        unmarshaller.setSchema(getSchema(version));
        requirement = (Requirement) unmarshaller.unmarshal(
            new FileInputStream(new File(requirementFile))
        );
        ClassAndFunctionRegistry.singleton().registerFunctions(requirement);
        return requirement;
    }
}
