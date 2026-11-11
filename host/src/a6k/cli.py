"""a6k: host tools for the ILCE-6000.

USB commands come from Sony-PMCA-RE (MIT, ma1co); `cam` replaces patch/otp.sh.
"""
import argparse
import os

DRIVERS = ['libusb', 'qemu']


def main() -> None:
    parser = argparse.ArgumentParser(prog='a6k', description=__doc__)
    sub = parser.add_subparsers(dest='command', title='commands', required=True)

    def usb_command(name: str, help: str) -> argparse.ArgumentParser:
        p = sub.add_parser(name, help=help, description=help)
        p.add_argument('-d', dest='driver', choices=DRIVERS, help='USB driver (default libusb)')
        return p

    usb_command('info', 'Show information about the camera connected via USB')
    p = usb_command('install', 'Install an apk on the camera over USB (no Tweak needed). '
                               'Without -f, only tests the connection.')
    p.add_argument('-f', dest='apkFile', type=argparse.FileType('rb'), help='apk file')
    p.add_argument('-o', dest='outFile', type=argparse.FileType('w'), help='write the result to this file')
    p = usb_command('firmware', 'Update the firmware')
    p.add_argument('-f', dest='datFile', type=argparse.FileType('rb'), required=True, help='firmware .dat file')
    p = usb_command('updatershell', 'Launch the firmware updater debug shell')
    mode = p.add_mutually_exclusive_group()
    mode.add_argument('-f', dest='fdatFile', type=argparse.FileType('rb'), help='firmware file')
    mode.add_argument('-m', dest='model', help='model name')
    sub.add_parser('serviceshell', help='Launch the service mode shell (libusb)')
    p = usb_command('guess_firmware', 'Guess the applicable firmware file')
    p.add_argument('-f', dest='file', type=argparse.FileType('rb'), required=True, help='input file')
    p = usb_command('gps', 'Update GPS assist data')
    p.add_argument('-f', dest='file', type=argparse.FileType('rb'), help='assistme.dat file')
    p = usb_command('stream', 'Read or write the streaming configuration')
    p.add_argument('-f', dest='file', type=argparse.FileType('w'), help='store current settings to file')
    p.add_argument('-w', dest='write', type=argparse.FileType('r'), help='program camera settings from file')
    p = usb_command('wifi', 'Read or write the Wi-Fi configuration')
    p.add_argument('-m', dest='multi', action='store_true', help='"Multi-WiFi" settings')
    p.add_argument('-f', dest='file', type=argparse.FileType('w'), help='store current settings to file')
    p.add_argument('-w', dest='write', type=argparse.FileType('r'), help='program camera settings from file')

    p = sub.add_parser('apk2spk', help='Convert apk to spk')
    p.add_argument('inFile', type=argparse.FileType('rb'))
    p.add_argument('outFile', type=argparse.FileType('wb'))
    p = sub.add_parser('spk2apk', help='Convert spk to apk')
    p.add_argument('inFile', type=argparse.FileType('rb'))
    p.add_argument('outFile', type=argparse.FileType('wb'))
    p = sub.add_parser('print_backup', help='Print the contents of a Backup.bin file')
    p.add_argument('backupFile', type=argparse.FileType('rb'))

    cam = sub.add_parser('cam', help='Dev commands over telnet/adb (camera on Wi-Fi with telnet running)')
    cam.add_argument('--host', default=os.environ.get('CAM'), help='camera IP (env CAM)')
    cam.add_argument('--wait', type=float, default=float(os.environ.get('WAIT', '4')),
                     help='seconds to wait for each telnet command (env WAIT)')
    cam_sub = cam.add_subparsers(dest='cam_command', required=True)
    cam_sub.add_parser('check', help='show each patch site: stock, patched or unexpected')
    p = cam_sub.add_parser('apply', help='apply patches now (all, or the named ones)')
    p.add_argument('names', nargs='*')
    p = cam_sub.add_parser('revert', help='restore stock bytes (all, or the named ones)')
    p.add_argument('names', nargs='*')
    cam_sub.add_parser('diag', help="read OneTouchPlay's fired flag (after power-on with HDMI connected)")
    cam_sub.add_parser('boot', help="run the installed app's power-on actions now and show the log")
    cam_sub.add_parser('log', help="show the app's power-on log and boot.conf")
    p = cam_sub.add_parser('shot', help='save one frame from the HDMI capture card')
    p.add_argument('file')
    p.add_argument('--video', default=os.environ.get('VIDEO', '/dev/video0'))

    args = parser.parse_args()

    if args.command == 'cam':
        from . import cam as c
        if args.cam_command == 'shot':
            return c.shot(args.file, args.video)
        if not args.host:
            cam.error('set the camera IP with --host or CAM')
        camera = c.Camera(args.host, args.wait)
        match args.cam_command:
            case 'check': c.check(camera)
            case 'apply': c.apply(camera, args.names)
            case 'revert': c.apply(camera, args.names, revert=True)
            case 'diag': c.diag(camera)
            case 'boot': c.boot(camera)
            case 'log': c.log(camera)
        return

    from .pmca import spk
    if args.command == 'apk2spk':
        return args.outFile.write(spk.dump(args.inFile.read()))
    if args.command == 'spk2apk':
        return args.outFile.write(spk.parse(args.inFile.read()))
    if args.command == 'print_backup':
        from .pmca.commands.backup import printBackupCommand
        return printBackupCommand(args.backupFile)

    from .pmca.commands import usb
    match args.command:
        case 'info': usb.infoCommand(args.driver)
        case 'install': usb.installCommand(args.driver, args.apkFile, args.outFile)
        case 'firmware': usb.firmwareUpdateCommand(args.datFile, args.driver)
        case 'updatershell': usb.updaterShellCommand(args.model, args.fdatFile, args.driver)
        case 'serviceshell': usb.senserShellCommand()
        case 'guess_firmware': usb.guessFirmwareCommand(args.file, args.driver)
        case 'gps': usb.gpsUpdateCommand(args.file, args.driver)
        case 'stream': usb.streamingCommand(args.write, args.file, args.driver)
        case 'wifi': usb.wifiCommand(args.write, args.file, args.multi, args.driver)


if __name__ == '__main__':
    main()
