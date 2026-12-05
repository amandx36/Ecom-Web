
import "./globals.css";

import { CartProvider } from "./context/CartContext";
import Navbar from "@/components/Navbar";

export const metadata = {
    title: "Ecom Web | Online Shopping",
    description: "Discover products and shop online."
};

export default function RootLayout({
    children
}: Readonly<{
    children: React.ReactNode;
}>) {

    return (
        <html lang="en">
            <body>
                <CartProvider>
                    <Navbar />
                    {children}
                </CartProvider>
            </body>
        </html>
    );
}
