package org.flowdigger.gradle.antlr;

import org.junit.Assert;
import org.junit.Test;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;

public class XmlBuilderTest {
    @Test
    public void preservesTextAndMixedContent() throws Exception {
        final XmlBuilder builder = new XmlBuilder();
        builder.writeXmlDeclaration();
        builder.writeStartElement("root");
        builder.writeStartElement("token");
        builder.writeAttribute("value", "a\r\n\t\"&");
        builder.writeCharacters("package");
        builder.writeEndElement();
        builder.writeStartElement("mixed");
        builder.writeStartElement("child");
        builder.writeCharacters("inside");
        builder.writeEndElement();
        builder.writeCharacters(" after\r\n<&");
        builder.writeStartElement("tail");
        builder.writeEndElement();
        builder.writeCharacters(" ");
        builder.writeEndElement();
        builder.writeStartElement("empty");
        builder.writeCharacters("");
        builder.writeEndElement();
        builder.writeEndElement();

        final String xml = builder.getXml();
        Assert.assertTrue(xml.contains("<token value=\"a&#13;&#10;&#9;&quot;&amp;\">package</token>"));
        final Element root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new InputSource(new StringReader(xml))).getDocumentElement();
        Assert.assertEquals("package", root.getElementsByTagName("token").item(0).getTextContent());
        Assert.assertEquals("inside after\r\n<& ", root.getElementsByTagName("mixed").item(0).getTextContent());
        Assert.assertEquals("", root.getElementsByTagName("empty").item(0).getTextContent());
        Assert.assertEquals("a\r\n\t\"&", ((Element) root.getElementsByTagName("token").item(0)).getAttribute("value"));
    }
}
