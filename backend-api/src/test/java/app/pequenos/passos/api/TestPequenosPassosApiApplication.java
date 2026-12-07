package app.pequenos.passos.api;

import org.springframework.boot.SpringApplication;

public class TestPequenosPassosApiApplication {

	public static void main(String[] args) {
		SpringApplication.from(PequenosPassosApiApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
