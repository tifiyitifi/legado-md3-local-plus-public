Feature: TXT smart TOC and readable text
  As a reader
  I want local TXT detection to respect my rules and reject unreadable files
  So that large or unusual text files open correctly without silent damage

  @unit:io.legado.app.localplus.toc.TxtTocSamplerTest
  Scenario: UTF-16 sampling starts on code unit boundaries
    Given a large UTF-16LE or UTF-16BE text file without a BOM
    When the smart TOC sampler reads windows across the file
    Then every window starts at an even byte offset
    And every window starts at a chapter title instead of half a code unit

  @unit:io.legado.app.localplus.toc.TxtTocApplyPolicyTest
  Scenario: A modified file does not overwrite the user TOC rule
    Given a book has a non-empty tocUrl
    And the local file has been modified
    And smart detection returns a confident new rule
    When the chapter list is rebuilt
    Then the existing tocUrl is kept
    And the detected rule is not applied automatically

  @unit:io.legado.app.localplus.toc.TxtTocApplyPolicyTest
  Scenario: A blank TOC rule accepts a confident detection
    Given a book has no tocUrl
    When smart detection returns an applicable chapter rule
    Then the detected rule is written to tocUrl
    And its volume rule is remembered

  @unit:io.legado.app.help.book.text.TextFileProbeTest
  Scenario: A BOM cannot disguise binary content
    Given a random binary sample prefixed with a UTF-16 BOM
    When the file is probed
    Then it is rejected as binary or encrypted
    And it is not imported as text

  @unit:io.legado.app.help.book.text.TextFileProbeTest
  Scenario: Bytes that no supported encoding can decode are rejected
    Given a sample that is neither valid UTF-8 nor GB18030
    When the file is probed
    Then it is reported as unknown
    And unknown text kinds are rejected like binary files

  @unit:io.legado.app.help.book.text.TxtBomTest
  Scenario: A short read still detects the UTF-8 BOM
    Given an input stream that returns at most one byte per read
    When the three-byte BOM prefix is read
    Then the prefix is read completely
    And the BOM is detected

  @unit:io.legado.app.ui.association.FileAssociationUniqueNameTest
  Scenario: Importing two different files with the same name keeps both
    Given the private books folder already contains "book.txt"
    When another file named "book.txt" is imported without a book folder
    Then the new file is saved as "book (1).txt"
    And the first file is not overwritten

  @manual
  Scenario: Reading a content URI does not truncate the file
    Given a content provider whose available() is smaller than the real file
    When a feature reads the URI with readBytes
    Then the returned bytes match the whole file
