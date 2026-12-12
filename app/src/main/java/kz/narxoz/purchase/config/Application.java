package kz.narxoz.purchase.config;

import kz.narxoz.purchase.persistence.PurchaseEntity;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;

@EntityScan(basePackageClasses = PurchaseEntity.class)
@SpringBootApplication(scanBasePackages = "kz.narxoz.purchase")
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
