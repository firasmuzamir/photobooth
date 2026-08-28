package com.photobooth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "photobooth")
public record PhotoboothProperties(
        String captureDir,           // where digiCamControl drops JPGs
        String processedDir,         // where final composites are written
        String overlayPath,          // the transparent magazine PNG
        String cameraControlCmdPath, // path to CameraControlCmd.exe
        String publicHost,           // LAN IP used to build QR download URLs

        // When true, "firing the shutter" just copies a bundled sample JPG into
        // the capture folder instead of running CameraControlCmd.exe. Lets the
        // whole pipeline be developed and demoed with no Nikon attached.
        // Defaults to false, so the real booth never simulates by accident.
        boolean cameraSimulation
) {}
