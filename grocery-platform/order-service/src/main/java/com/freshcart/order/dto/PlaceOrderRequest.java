package com.freshcart.order.dto;

import jakarta.validation.constraints.NotBlank;

public class PlaceOrderRequest {
    @NotBlank
    private String deliveryAddress;

    public String getDeliveryAddress() { return deliveryAddress; }
    public void setDeliveryAddress(String deliveryAddress) { this.deliveryAddress = deliveryAddress; }
}
