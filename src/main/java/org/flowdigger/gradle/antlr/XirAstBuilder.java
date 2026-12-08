package org.flowdigger.gradle.antlr;

import org.flowdigger.xir.Xir1Emitter;
import org.flowdigger.xir.XirName;
import org.flowdigger.xir.XirProfile;
import org.flowdigger.xir.XirSerializer;

import java.io.IOException;
import java.io.StringWriter;

final class XirAstBuilder implements AstBuilder {
    private final StringWriter output = new StringWriter();
    private final Xir1Emitter emitter;

    XirAstBuilder(final XirSerializer.OutputFormat format) throws IOException {
        emitter = new Xir1Emitter(output, XirProfile.DOCUMENT, format == XirSerializer.OutputFormat.BEAUTIFIED, true);
        emitter.startSequence();
        emitter.startDocument();
    }

    @Override
    public void writeStartElement(final String name) throws IOException {
        emitter.startElement(new XirName("", name, ""));
    }

    @Override
    public void writeAttribute(final String name, final String value) throws IOException {
        emitter.attribute(new XirName("", name, ""), value);
    }

    @Override
    public void writeCharacters(final String text) throws IOException {
        emitter.text(text == null ? "" : text);
    }

    @Override
    public void writeEndElement() throws IOException {
        emitter.endElement();
    }

    String getXir() throws IOException {
        emitter.endDocument();
        emitter.endSequence();
        return output.toString();
    }
}
