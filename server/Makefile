.PHONY: run build test fmt vet

run:
	go run ./cmd/legato-server

build:
	mkdir -p bin
	go build -o bin/legato-server ./cmd/legato-server

test:
	go test ./...

fmt:
	go fmt ./...

vet:
	go vet ./...
