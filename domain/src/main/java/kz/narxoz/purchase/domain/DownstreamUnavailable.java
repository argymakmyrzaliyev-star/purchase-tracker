package kz.narxoz.purchase.domain;

public class DownstreamUnavailable extends RuntimeException {
    public DownstreamUnavailable(String message) { super(message); }
}
