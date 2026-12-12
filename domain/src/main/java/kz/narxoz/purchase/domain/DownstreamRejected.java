package kz.narxoz.purchase.domain;

public class DownstreamRejected extends RuntimeException {
    public DownstreamRejected(String message) { super(message); }
}
