package com.photobooth.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

class QrCodeServiceTest {

    @Test
    void generatesScannableQr() throws Exception {
        byte[] png = new QrCodeService().generatePng("http://192.168.137.1:8080/photo/test");
        assertTrue(png.length > 0);
        Files.write(Path.of("qr-test.png"), png);
    }
}