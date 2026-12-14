package com.urbanpulse.config;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.urbanpulse.service.CloudinaryImageStorage;
import com.urbanpulse.service.ImageStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.type.AnnotatedTypeMetadata;

@Configuration
@EnableScheduling
public class CloudinaryConfiguration {

    @Bean
    @Conditional(CloudinaryConfiguredCondition.class)
    public Cloudinary cloudinary(
            @Value("${urbanpulse.cloudinary.cloud-name}") String cloudName,
            @Value("${urbanpulse.cloudinary.api-key}") String apiKey,
            @Value("${urbanpulse.cloudinary.api-secret}") String apiSecret) {
        return new Cloudinary(ObjectUtils.asMap(
                "cloud_name", cloudName,
                "api_key", apiKey,
                "api_secret", apiSecret,
                "secure", true));
    }

    @Bean
    @Conditional(CloudinaryConfiguredCondition.class)
    public ImageStorage imageStorage(Cloudinary cloudinary) {
        return new CloudinaryImageStorage(cloudinary);
    }

    public static class CloudinaryConfiguredCondition implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return hasValue(context, "urbanpulse.cloudinary.cloud-name")
                    && hasValue(context, "urbanpulse.cloudinary.api-key")
                    && hasValue(context, "urbanpulse.cloudinary.api-secret");
        }

        private boolean hasValue(ConditionContext context, String key) {
            String value = context.getEnvironment().getProperty(key);
            return value != null && !value.trim().isEmpty();
        }
    }
}
