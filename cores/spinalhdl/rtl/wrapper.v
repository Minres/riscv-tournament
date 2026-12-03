module wrapper (
  input  wire          io_btn,
  output wire [7:0]    io_led,
  input  wire          clk
);

  wire       [7:0]    core_io_led;
  wire reset;

  CC_USR_RSTN usr_rst (
    .USR_RSTN(reset)
  );

  MyTopLevel core (
    .io_btn (io_btn          ), //i
    .io_led (core_io_led[7:0]), //o
    .clk    (clk             ), //i
    .reset  (reset           )  //i
  );
  assign io_led = core_io_led;

endmodule