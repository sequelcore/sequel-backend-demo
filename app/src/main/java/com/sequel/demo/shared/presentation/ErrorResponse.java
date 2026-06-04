package com.sequel.demo.shared.presentation;

public record ErrorResponse(int status, String error, String message) {}
