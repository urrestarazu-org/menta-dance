package com.menta.bff.application.dto;

/** How an attendance was recorded upstream (#366): the student's QR at the reader or a manual check-in. */
public enum AttendanceCheckInKind {
    QR,
    MANUAL
}
