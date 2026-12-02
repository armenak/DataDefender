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

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;

/**
 * JAXB class for a table's &lt;truncate/&gt; element, removing every row with
 * TRUNCATE TABLE.
 *
 * Unlike &lt;delete all="true"/&gt;, most databases refuse to truncate a table
 * referenced by a foreign key, and some (e.g. MySQL, Oracle) commit it
 * immediately so it can't be rolled back.
 *
 * @author Zaahid Bateson
 */
@XmlAccessorType(XmlAccessType.NONE)
public class Truncate extends Switchable implements TableOperation {
}
