.PHONY: up down run generate-data test-unit test-functional verify-coverage \
	install-ui run-ui test-ui run-test-host
MVN = mvn -q -f backend/pom.xml
NPM = npm --prefix frontend --silent

up:
	@docker compose up -d --quiet-pull --wait
	@echo "postgres, wiremock and floci are up"

down:
	@docker compose down

run:
	$(MVN) spring-boot:run -Dspring-boot.run.profiles=local

# Needs `make up`
generate-data:
	$(MVN) test -Dtest=TestDataTest -Dgenerate-data=true
	@curl -sf -X POST http://localhost:8089/__admin/mappings/reset
	@echo "mappings written and reloaded"

test-unit:
	$(MVN) test

# Needs `make up`
test-functional:
	$(MVN) verify -DskipUnitTests=true

# Needs `make up`
verify-coverage:
	$(MVN) clean verify -Pcoverage
	@# JaCoCo skips its checks without data, so missing data must fail here
	@test -s backend/target/jacoco.exec && test -s backend/target/jacoco-it.exec || { echo "no coverage data"; exit 1; }
	@$(MAKE) --no-print-directory test-ui
	@echo "coverage gates passed"

install-ui:
	@npm --prefix frontend ci --no-audit --no-fund

# Needs `make run` in another terminal
run-ui:
	@$(NPM) run dev

# Needs `make install-ui`
test-ui:
	@$(NPM) test

# Builds the remote, serves it on 5173 and loads it in a host on 5174
run-test-host:
	@$(NPM) run build
	@$(NPM) run preview & trap "kill $$!" EXIT; $(NPM) run test-host
