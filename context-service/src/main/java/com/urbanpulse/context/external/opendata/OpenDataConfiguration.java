package com.urbanpulse.context.external.opendata;

import com.urbanpulse.context.enums.UrbanAreaType;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(OpenDataProperties.class)
class OpenDataConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    DatasetAdapter neighbourhoodAdapter(GeoJsonReader reader) {
        return new UrbanAreaAdapter(reader, OpenDataSource.MALAGA_NEIGHBOURHOODS, UrbanAreaType.BARRIO,
                "ID_BARRIO", "NOMBARRIO");
    }

    @Bean
    DatasetAdapter districtAdapter(GeoJsonReader reader) {
        return new UrbanAreaAdapter(reader, OpenDataSource.MALAGA_DISTRICTS, UrbanAreaType.DISTRITO,
                "ID_DISMUNI", "NOMBRE");
    }
}
