up:
	node infrastructure/scripts/init.mjs
	docker compose up -d --build --wait
down:
	docker compose down
test:
	cd backend && mvn test
	cd frontend && npm run check && npm test
