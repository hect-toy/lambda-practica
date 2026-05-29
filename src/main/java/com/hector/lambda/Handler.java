package com.hector.lambda;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.S3Event;
import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification.S3EventNotificationRecord;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

import javax.imageio.ImageIO;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

public class Handler implements RequestHandler<S3Event, String> {

    private final S3Client s3Client;
    private final String bucket;
    private final String region;

    public Handler() {
        Properties properties = loadProperties("application.properties");
        this.bucket = properties.getProperty("aws.s3.bucket");
        this.region = properties.getProperty("aws.s3.region");

        this.s3Client = S3Client.builder()
                .region(Region.US_EAST_2)
                .build();
    
    }

    private Properties loadProperties(String resourceName) {
        Properties properties = new Properties();
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resourceName)) {
            if (stream == null) {
                throw new IllegalStateException("No se encontró " + resourceName + " en el classpath");
            }
            properties.load(stream);
        } catch (IOException e) {
            throw new RuntimeException("Error cargando " + resourceName, e);
        }
        return properties;
    }
    
    @Override
    public String handleRequest(S3Event s3Event, Context context) {

        var logger = context.getLogger();
        logger.log("el  bucket es " + bucket);
        logger.log("el  region es " + region);
        try{
            // 1. Obtener la información del evento de S3
            S3EventNotificationRecord record = s3Event.getRecords().get(0);
            String bucketName = record.getS3().getBucket().getName();
            String objectKey = record.getS3().getObject().getUrlDecodedKey();

            logger.log("Archivo subido: " + objectKey + " al bucket: " + bucketName);

            if(!objectKey.toLowerCase().endsWith(".jpg")){
                logger.log("El Archivo no es una imagen (JPG/PNG). Ignorando.");
                return "El Archivo no es una imagen (JPG/PNG). Ignorando.";
            }

            // 2. Descargar la imagen desde S3
            InputStream s3ObjectStream = s3Client.getObject(GetObjectRequest.builder()
                    .bucket(bucketName)
                    .key(objectKey)
                    .build());

            BufferedImage image = ImageIO.read(s3ObjectStream);
            
            // 3. Redimensionar la imagen (Ej: 400x400 px)
            logger.log("Redimendionado de imagen...");
            BufferedImage resizedImage = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = resizedImage.createGraphics();
            g.drawImage(image, 0, 0, 400, 400, null);
            g.dispose();
            
            // 4. Escribir la imagen optimizada a un Buffer de bytes
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            String fotmat = objectKey.endsWith(".png")
                    ? "png"
                    : "jpg";
            ImageIO.write(resizedImage, fotmat, outputStream);
            
            // 5. Subir la nueva imagen al bucket de destino
            logger.log("Subiendo imagen optimizada a S3...");
            // Limpiamos el key por si S3 nos manda el prefijo "origen/" en el evento
            String cleanKey = objectKey.replace("origen/", "");
            s3Client.putObject(
                PutObjectRequest.builder()
                    .bucket(bucket)
                    .key("destino/imagen-" + cleanKey)
                    .contentType("image/" + fotmat)
                    .build(),
                    RequestBody.fromBytes(outputStream.toByteArray())
            );

           logger.log("¡Proceso completado con éxito para: " + objectKey + "!");
            return "Ok";
        } catch (Exception e) {
           logger.log("ERROR crítico procesando la imagen: " + e.getMessage());
            throw new RuntimeException(e);
        }
    }
}

