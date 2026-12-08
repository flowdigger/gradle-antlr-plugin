package org.flowdigger.gradle.antlr;

import java.io.IOException;

interface AstBuilder {
    void writeStartElement(String name) throws IOException;
    void writeAttribute(String name, String value) throws IOException;
    void writeCharacters(String text) throws IOException;
    void writeEndElement() throws IOException;
}
