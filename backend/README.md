# FoodAI backend (MVP)

JDK 21 and the Maven Wrapper are required. Keep `spring.jpa.hibernate.ddl-auto=validate`.

## Existing local setup

```powershell
.\config\Start-Local.ps1
```

The same command reads your existing JWT file unchanged and the private MySQL/Cloudinary file. No credentials are printed, rotated or requested again. Staging URL is enforced through process/CLI settings, then checked against Spring's resolved Environment and the actual DataSource before Hibernate. The launcher does not initialize schema or invoke migrations. It restores process environment overrides on exit.

For a read-only startup check: `.\config\Start-Local.ps1 -ReadOnlyCheck`. This uses a random port and read-only pooled connections; stop it with Ctrl+C after startup. Normal startup binds to localhost:8080.

## New checkout only

1. Arrange a separately approved fresh staging setup using [database/README.md](../database/README.md). Stop if staging already exists; never overwrite it.
2. Put your own MySQL/Cloudinary settings once in ignored `config/credentials.local.properties`, using `config/application.example.properties` as a template. Environment variables also work. Do not overwrite any existing private file.
3. Run the launcher. Only when `config/application.properties` is absent, it creates a random private JWT key without printing it. Existing keys are never replaced. Missing DB credentials fail the identity check rather than prompting or falling back to another database.
4. Start the separate real AI service, normally on 127.0.0.1:8000. `FOODAI_AI_BASE_URL` can select its full `/predict` URL. Existing local/environment settings are reused.

## Regression tests without MySQL

```powershell
.\mvnw.cmd -o '-Dtest=NutritionCalculatorTest,FoodDiaryServiceTest,OwnershipTest,AiCallbackTest,CatalogNutritionDecouplingTest,RecognitionResultIngestionServiceTest,JwtTokenServiceTest,SecurityConfigTest,MvpHttpContractTest' test
```

These selected tests use mocks and do not connect to MySQL. Remove `-o` on a new machine that needs dependencies. Real DB integration tests, including NutritionEndpointIntegrationTest, require explicit staging opt-in and scope verification. Do not run them during read-only work. See root [README.md](../README.md) for full-stack Docker startup and E2E verification.
