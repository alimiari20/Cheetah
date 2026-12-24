import java.awt.*;
import java.awt.event.*;

public class Focus {
  public static void premain(String args) {
    Toolkit.getDefaultToolkit()
        .addAWTEventListener(
            e -> {
              if (e.getID() == WindowEvent.WINDOW_OPENED && e.getSource() instanceof Frame f) {
                Desktop.getDesktop().requestForeground(true);
                f.toFront();
                f.requestFocus();
              }
            },
            AWTEvent.WINDOW_EVENT_MASK);
  }
}
