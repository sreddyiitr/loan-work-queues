.PHONY: up down run test-unit test-functional verify-coverage
MVN = mvn -q -f backend/pom.xml

up:
	@docker compose up -d --quiet-pull --wait
	@echo "postgres, wiremock and floci are up"

down:
	@docker compose down

run:
	$(MVN) spring-boot:run -Dspring-boot.run.profiles=local

test-unit:
	$(MVN) test

# Needs `make up`
test-functional:
	$(MVN) verify -DskipUnitTests=true

# Needs `make up`
verify-coverage:
	$(MVN) clean verify -Pcoverage
