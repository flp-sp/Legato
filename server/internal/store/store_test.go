package store

import "testing"

func TestNormalizeName(t *testing.T) {
	tests := []struct {
		in   string
		want string
	}{
		{"Geral", "geral"},
		{"  Rock   Nacional  ", "rock nacional"},
		{"", ""},
		{"  ", ""},
	}

	for _, tt := range tests {
		if got := NormalizeName(tt.in); got != tt.want {
			t.Fatalf("NormalizeName(%q) = %q; want %q", tt.in, got, tt.want)
		}
	}
}
