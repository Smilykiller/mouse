using System.Text;

namespace AirGlideDesktop;

internal static class HttpTransfer
{
    public static string ReadHeader(Stream stream)
    {
        using var bytes = new MemoryStream();
        int matched = 0;
        byte[] terminator = { 13, 10, 13, 10 };
        while (matched < terminator.Length)
        {
            int value = stream.ReadByte();
            if (value < 0) throw new EndOfStreamException("Incomplete request header");
            bytes.WriteByte((byte)value);
            matched = value == terminator[matched] ? matched + 1 : (value == 13 ? 1 : 0);
            if (bytes.Length > 16384) throw new InvalidDataException("Header too large");
        }
        return Encoding.UTF8.GetString(bytes.ToArray());
    }

    public static void CopyBody(Stream input, Stream output, long remaining)
    {
        if (remaining < 0) throw new InvalidDataException("Invalid content length");
        byte[] buffer = new byte[65536];
        while (remaining > 0)
        {
            int read = input.Read(buffer, 0, (int)Math.Min(buffer.Length, remaining));
            if (read == 0) throw new EndOfStreamException("Transfer interrupted");
            output.Write(buffer, 0, read);
            remaining -= read;
        }
    }
}
