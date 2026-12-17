package ru.shpakova.marketplace.exceptions

class ReservationIdConflictException : RuntimeException("Reservation ID is already bound to different data")
