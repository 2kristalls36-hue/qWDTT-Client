package main

import (
	"fmt"
	"testing"
	"time"
)

func TestCredentialsExpiryFromVK(t *testing.T) {
	now := time.Unix(1_800_000_000, 0)
	def := now.Add(credentialLifetime - cacheSafetyMargin)

	// TURN REST: «<время окончания>:<пользователь>» — креды живут до него.
	end := now.Add(6 * time.Hour)
	got, fromVK := credentialsExpiry(fmt.Sprintf("%d:abc", end.Unix()), now)
	if !fromVK || !got.Equal(end.Add(-cacheSafetyMargin)) {
		t.Fatalf("seconds: got %v %v, want %v", got, fromVK, end.Add(-cacheSafetyMargin))
	}
	// В миллисекундах — так же.
	got, fromVK = credentialsExpiry(fmt.Sprintf("%d:abc", end.UnixMilli()), now)
	if !fromVK || !got.Equal(end.Add(-cacheSafetyMargin)) {
		t.Fatalf("millis: got %v %v", got, fromVK)
	}

	// Всё прочее — значение по умолчанию.
	for _, user := range []string{
		"abc",      // не TURN REST
		"user:abc", // не время
		fmt.Sprintf("%d:abc", now.Add(-time.Hour).Unix()),      // в прошлом
		fmt.Sprintf("%d:abc", now.Add(5*time.Minute).Unix()),   // раньше 10 минут
		fmt.Sprintf("%d:abc", now.Add(30*24*time.Hour).Unix()), // дальше недели
		":abc",
	} {
		got, fromVK := credentialsExpiry(user, now)
		if fromVK || !got.Equal(def) {
			t.Fatalf("%q: got %v %v, want default %v", user, got, fromVK, def)
		}
	}
}
