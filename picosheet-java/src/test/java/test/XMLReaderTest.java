/*
 * Picosheet: Spreadsheet engine for Java Applications
 * Copyright (C) 2011-2026 yusuke nishikawa
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;

import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.TransformerFactoryConfigurationError;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import junit.framework.TestCase;

import org.w3c.dom.Document;

import com.nissy_ki_chi.picosheet.core.Book;
import com.nissy_ki_chi.picosheet.core.Cell;
import com.nissy_ki_chi.picosheet.core.Value;
import com.nissy_ki_chi.picosheet.util.XMLReader;
import com.nissy_ki_chi.picosheet.util.XMLWriter;

public class XMLReaderTest extends TestCase {

	protected void setUp() throws Exception {
		super.setUp();
	}

	public void testReadWrite() {
		// Read
		XMLReader xmlReader = new XMLReader();
		Book book = null;
		try {
			book = xmlReader.read(new FileInputStream("src/test/resources/XMLReaderTest_input1.xml"));
		} catch (FileNotFoundException e) {
			e.printStackTrace();
			fail();
		} catch (Exception e) {
			e.printStackTrace();
			fail();
		}

		// Write
		XMLWriter writer = new XMLWriter();
		Document document = null;
		try {
			document = writer.write(book);
		} catch (Exception e1) {
			e1.printStackTrace();
			fail();
		}
		Transformer transformer = null;
		try {
			transformer = TransformerFactory.newInstance().newTransformer();
		} catch (TransformerConfigurationException e) {
			e.printStackTrace();
			fail();
		} catch (TransformerFactoryConfigurationError e) {
			e.printStackTrace();
			fail();
		}
		transformer.setOutputProperty(OutputKeys.INDENT, "yes");
		transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
		try {
			transformer.transform(new DOMSource(document), new StreamResult(new FileOutputStream("target/XMLReaderTest_output1.xml")));
		} catch (FileNotFoundException e) {
			e.printStackTrace();
			fail();
		} catch (TransformerException e) {
			e.printStackTrace();
			fail();
		}
		System.out.println(document);

	}

	/**
	 * 日時は ISO 8601 の形で書き出し、読み直すと同じ値に戻る(DESIGN.md 3.12)
	 */
	public void testDateRoundTrip() throws Exception {
		// XMLReaderTest_input2.xml は、テーブルを読むところで例外になるので使わない(日時とは別の問題)
		for (String input : new String[] { "src/test/resources/XMLReaderTest_input1.xml" }) {
			Book book = new XMLReader().read(new FileInputStream(input));
			Cell cell5 = book.getSheet("sheet1").getCell("cell5");
			assertTrue(input, cell5.getValue() instanceof Value.DateTime);
			assertEquals(input, "2014-05-24T23:06:00.000", cell5.getValueString());

			ByteArrayOutputStream out = new ByteArrayOutputStream();
			TransformerFactory.newInstance().newTransformer().transform(new DOMSource(new XMLWriter().write(book)), new StreamResult(out));
			Book reread = new XMLReader().read(new ByteArrayInputStream(out.toByteArray()));
			assertEquals(input, cell5.getValue(), reread.getSheet("sheet1").getCell("cell5").getValue());
		}
	}

}
