# Room Correction

Your room changes how your speakers sound. Room correction measures this with the microphone of your phone and corrects it on the server. The feature is experimental.

**Room correction** shows in the menu of a player only if the server supports room correction and your user has permission to change the player settings. A group player has no room correction: open it from one of the speakers in the group.

## Saved Corrections

The room correction page of a player lists its saved corrections.

- Select a correction to play it, or select **Off** to play without correction.
- Open the menu of a correction to rename it, delete it or adjust it.
- While the player is grouped, its room correction is paused. It comes back when you ungroup the player.

## Measure Your Room

The server needs a direct connection to the app to measure. Measuring does not work over a remote connection.

1. Open the room correction page of a player, then tap **Measure your room**.
2. Select **My seat** or **Whole room**.
3. Take the case off and turn the phone upside down, so that its microphone points up. If your microphone is somewhere else, tap **My microphone is somewhere else**.
4. Start the noise and set the test volume until the microphone hears the speaker well.
5. The microphone check makes sure that the room is quiet enough and that the speaker plays the test tones.
6. Hold the phone at each spot that the app shows. The phone vibrates when a spot is recorded.
7. When the result is ready, listen to it with your own music. Then save it.

Measuring takes about 5 to 10 minutes. Keep the room quiet while the test tones play.

The microphone records only on the steps that need it, and only while the app is in front. If you leave the app during a step, the step stops and you measure it again. The recording goes only to your own Music Assistant server.

### Measure With a Calibrated Microphone

A measurement microphone connected to the phone gives a more accurate result than the microphone of the phone. Plug it in, then tap **My microphone is somewhere else** and **I use a calibrated microphone connected to my phone**.

- Add the calibration file that came with your microphone, or select one that is already on your server. The files stay on your server for your next measurement.
- **Continue** works only once the app records with the connected microphone. If the phone records with its own microphone, plug the measurement microphone in again.
- At each spot, point the microphone the way its maker says.

### Change the Sound

Before you save a result, tap **Adjust the sound** to change the character, the bass and the treble. **Advanced settings** changes what gets corrected and how precisely. You do not need the advanced settings for a good result.

**Virtual bass** makes the bass a small speaker cannot play easier to hear. The switch shows below the treble only for a speaker that plays little low bass. It is on by default after a new measurement. **Reset advanced settings** does not change it.

**Mono speaker** in the advanced settings of the setup measures and corrects one channel only, for a speaker that plays mono.

**Keep the recordings** in the advanced settings of the setup stores what the microphone records on your server, so you can download it later. They stay until you delete the corrections saved from that measurement. If you stop a measurement or do not save its result, the server keeps them for up to 7 days. Without the switch, the server writes no recording to disk.

### A Measurement That Is Still Open

Leaving the room correction page ends a measurement. If the system closes the app while it is in the background, the measurement stays open on the server, and so does a measurement that another device started. When you open the room correction page of the player again, it offers to continue the measurement or to stop it. An unsaved result stays until you save or discard it. If the system closes the app while you adjust a saved correction, your changes stay open in the same way.

## Adjust a Saved Correction

Open the menu of a saved correction, then tap **Adjust**. Change the sound or the advanced settings, then tap **Save changes**. If you leave without saving, the correction stays as it was.

## Measure From the Web App

The web app of Music Assistant cannot record. It shows a QR code instead. Scan the QR code with your phone to open the app:

- The QR code of a player asks whether to measure the room for that player.
- The QR code of a running measurement asks whether to use this phone as the microphone. If another phone records the measurement, that phone stops when you continue.

Refer to [Deep Links](deep-links.md#room-correction-links) for the link format.
